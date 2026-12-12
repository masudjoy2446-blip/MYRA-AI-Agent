package com.example.ui.screens

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.service.BluetoothPeerController
import com.example.service.DiscoveredBluetoothDevice
import com.example.service.PcHidController
import com.example.service.PcHidState
import com.example.service.PeerLinkState
import com.example.service.WifiDiscoveredDevice
import com.example.service.WifiLanRemoteController
import com.example.service.WifiLinkState
import com.example.ui.components.GlassCard
import com.example.ui.components.PurpleIconBadge
import com.example.ui.components.ReadyBadge
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.EmeraldReady
import com.example.ui.theme.NeonCyanAccent
import com.example.ui.theme.ObsidianContainer
import com.example.ui.theme.ObsidianContainerHigh
import com.example.ui.theme.VibrantViolet
import com.example.ui.theme.VioletDeep
import com.example.viewmodel.ControlAutomationViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun PcControlTab(viewModel: ControlAutomationViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val pcHid = viewModel.pcHid
    val peer = viewModel.bluetoothPeer
    val wifiRemote = viewModel.wifiRemote

    if (pcHid == null) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                "Bluetooth Remote Controller unavailable in preview context.",
                style = MaterialTheme.typography.bodyMedium
            )
        }
        return
    }

    val hidState by pcHid.state.collectAsStateWithLifecycle()
    val macroState by viewModel.macroState.collectAsStateWithLifecycle()
    val savedMacros by viewModel.savedMacros.collectAsStateWithLifecycle()
    val discoveredDevices by (peer?.discoveredDevices?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(emptyList()) })
    val isScanning by (peer?.isScanning?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(false) })
    val peerNote by (peer?.statusNote?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf<String?>(null) })
    val connectedAudioAddresses by (peer?.connectedAudioAddresses?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(emptySet<String>()) })
    val connectingAudioAddress by (peer?.connectingAudioAddress?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf<String?>(null) })
    val peerLinkState by (peer?.linkState?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(PeerLinkState.DISCONNECTED) })
    val connectedPeerName by (peer?.connectedPeerName?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf<String?>(null) })

    val wifiLinkState by (wifiRemote?.linkState?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(WifiLinkState.DISCONNECTED) })
    val wifiDevices by (wifiRemote?.discoveredDevices?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(emptyList()) })
    val wifiScanning by (wifiRemote?.isScanning?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(false) })
    val wifiConnectedDevice by (wifiRemote?.connectedDevice?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf<WifiDiscoveredDevice?>(null) })
    val wifiStatusNote by (wifiRemote?.statusNote?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf<String?>(null) })
    val wifiLocalIp by (wifiRemote?.localWifiIp?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf<String?>(null) })
    val isOnWifi by (wifiRemote?.isOnWifi?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(false) })
    val wifiScreenBitmap by (wifiRemote?.remoteScreenBitmap?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf<Bitmap?>(null) })
    val wifiScreenUpdatedAtMs by (wifiRemote?.remoteScreenUpdatedAtMs?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(0L) })
    val wifiScreenMirrorActive by (wifiRemote?.isScreenMirrorActive?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(false) })

    val btScreenBitmap by (peer?.remoteScreenBitmap?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf<Bitmap?>(null) })
    val btScreenUpdatedAtMs by (peer?.remoteScreenUpdatedAtMs?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(0L) })
    val btScreenMirrorActive by (peer?.isScreenMirrorActive?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(false) })

    var remoteMode by remember { mutableIntStateOf(0) } // 0 = Remote, 1 = Touchpad, 2 = Keyboard
    val requestedMode by viewModel.requestedBtRemoteMode.collectAsStateWithLifecycle()
    LaunchedEffect(requestedMode) {
        requestedMode?.let { mode ->
            remoteMode = mode
            viewModel.consumeRequestedBtRemoteMode()
        }
    }
    var preferRemoteShortcutTarget by remember { mutableStateOf(true) }
    var sensitivity by remember { mutableFloatStateOf(1.6f) }
    var textToType by remember { mutableStateOf("") }
    var customWorkflowCmd by remember { mutableStateOf("notepad") }

    val btPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        pcHid.refreshState()
        peer?.refreshPairedDevices()
        val msg = pcHid.registerHidProfile()
        viewModel.reportPcStatus(msg)
    }

    val discoverableLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        pcHid.refreshState()
    }

    val enableBtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        pcHid.refreshState()
        peer?.refreshPairedDevices()
    }

    DisposableEffect(lifecycleOwner, pcHid, peer, wifiRemote) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                pcHid.refreshState()
                peer?.refreshPairedDevices()
                wifiRemote?.refreshNetworkInfo()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            peer?.stopNearbyScan()
            wifiRemote?.stopWifiScan()
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val activeRemoteTargetName = when {
        wifiLinkState == WifiLinkState.CONNECTED_CONTROLLER ||
            wifiLinkState == WifiLinkState.CONNECTED_CAST_TV -> wifiConnectedDevice?.name
        peerLinkState == PeerLinkState.CONNECTED_CONTROLLER -> connectedPeerName
        hidState.isReadyToSend -> hidState.connectedHostName
        else -> null
    }
    val hasAppRemoteTarget = wifiLinkState == WifiLinkState.CONNECTED_CONTROLLER ||
        wifiLinkState == WifiLinkState.CONNECTED_CAST_TV ||
        peerLinkState == PeerLinkState.CONNECTED_CONTROLLER ||
        hidState.isReadyToSend

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Universal Bluetooth Device Hub & Scanner Card
        BluetoothRemoteConnectionCard(
            hidState = hidState,
            peer = peer,
            discoveredDevices = discoveredDevices,
            isScanning = isScanning,
            peerStatusNote = peerNote,
            connectedAudioAddresses = connectedAudioAddresses,
            connectingAudioAddress = connectingAudioAddress,
            peerLinkState = peerLinkState,
            connectedPeerName = connectedPeerName,
            onRefresh = {
                pcHid.refreshState()
                peer?.refreshPairedDevices()
            },
            onGrantPermissions = {
                val perms = (pcHid.requiredRuntimePermissions().toSet() +
                    (peer?.requiredRuntimePermissions()?.toSet() ?: emptySet())).toTypedArray()
                if (perms.isNotEmpty()) {
                    btPermLauncher.launch(perms)
                } else {
                    pcHid.refreshState()
                }
            },
            onEnableBluetooth = {
                try {
                    enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                } catch (_: Exception) {
                    context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                }
            },
            onMakeDiscoverable = {
                pcHid.registerHidProfile()
                try {
                    discoverableLauncher.launch(pcHid.buildDiscoverableIntent())
                } catch (_: Exception) {
                    context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                }
            },
            onScanToggle = {
                if (peer == null) return@BluetoothRemoteConnectionCard
                if (!peer.hasScanPermission() || !peer.hasBluetoothPermission()) {
                    btPermLauncher.launch(peer.requiredRuntimePermissions())
                } else if (isScanning) {
                    peer.stopNearbyScan()
                } else {
                    peer.startNearbyScan()
                }
            },
            onOpenBtSettings = {
                try {
                    context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                } catch (_: Exception) {
                }
            },
            onConnectHost = { address ->
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                pcHid.connectHost(address)
            },
            onDisconnectHost = {
                pcHid.disconnectHost()
            },
            onForceConnectDiscovered = { dev ->
                if (peer == null) return@BluetoothRemoteConnectionCard
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                when (dev.category) {
                    "phone" -> peer.connectToPeer(dev.address)
                    "audio" -> peer.connectAudioOrClassicDevice(dev.address, allowBondFallback = false)
                    else -> {
                        pcHid.registerHidProfile()
                        pcHid.connectHost(dev.address)
                    }
                }
            },
            onPairAndConnectDiscovered = { dev ->
                if (peer == null) return@BluetoothRemoteConnectionCard
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                if (dev.category == "audio") {
                    peer.pairAndConnect(dev.address, asAudioProfile = true)
                } else {
                    peer.pairForHidDevice(dev.address) { bondedAddress ->
                        pcHid.refreshState()
                        pcHid.connectHost(bondedAddress)
                    }
                }
            },
            onConnectAudio = { address ->
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                peer?.connectAudioOrClassicDevice(address)
            },
            onDisconnectAudio = { address ->
                peer?.disconnectAudioDevice(address)
            },
            onLinkPeer = { address ->
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                peer?.connectToPeer(address)
            },
            onDisconnectPeer = {
                peer?.disconnect()
            }
        )

        // 2. Same-Wi-Fi Device Discovery & Remote Control Card
        if (wifiRemote != null) {
            WifiLanConnectionCard(
                linkState = wifiLinkState,
                isOnWifi = isOnWifi,
                localWifiIp = wifiLocalIp,
                isScanning = wifiScanning,
                discoveredDevices = wifiDevices,
                connectedDevice = wifiConnectedDevice,
                statusNote = wifiStatusNote,
                onRefresh = { wifiRemote.refreshNetworkInfo() },
                onScanToggle = {
                    if (wifiScanning) wifiRemote.stopWifiScan() else wifiRemote.scanWifiDevices()
                },
                onToggleReceiver = {
                    if (wifiLinkState == WifiLinkState.LISTENING_RECEIVER ||
                        wifiLinkState == WifiLinkState.CONNECTED_RECEIVER
                    ) {
                        wifiRemote.disconnect()
                    } else {
                        wifiRemote.startWifiReceiver()
                    }
                },
                onConnectDevice = { dev ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    wifiRemote.connectToDevice(dev)
                },
                onDisconnect = { wifiRemote.disconnect() }
            )
        }

        // 2b. Live Connected Device Screen Preview (3.5s auto-refresh + tap-to-touch)
        val useWifiScreen = wifiLinkState == WifiLinkState.CONNECTED_CONTROLLER && wifiRemote != null
        val useBtScreen = !useWifiScreen && peerLinkState == PeerLinkState.CONNECTED_CONTROLLER && peer != null
        if (useWifiScreen || useBtScreen) {
            LiveRemoteScreenMirrorCard(
                isLinkedController = true,
                deviceName = if (useWifiScreen) wifiConnectedDevice?.name else connectedPeerName,
                transportLabel = if (useWifiScreen) "Wi-Fi" else "Bluetooth",
                screenBitmap = if (useWifiScreen) wifiScreenBitmap else btScreenBitmap,
                updatedAtMs = if (useWifiScreen) wifiScreenUpdatedAtMs else btScreenUpdatedAtMs,
                isMirrorActive = if (useWifiScreen) wifiScreenMirrorActive else btScreenMirrorActive,
                onToggleMirror = { enable ->
                    if (useWifiScreen) {
                        wifiRemote?.setScreenMirrorEnabled(enable, 3500L)
                    } else {
                        peer?.setScreenMirrorEnabled(enable, 3500L)
                    }
                },
                onCaptureOnce = {
                    if (useWifiScreen) {
                        wifiRemote?.requestRemoteScreenshotOnce(silent = false)
                    } else {
                        peer?.requestRemoteScreenshotOnce(silent = false)
                    }
                },
                onTapNormalized = { rx, ry ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (useWifiScreen) {
                        wifiRemote?.sendRemoteTapRatio(rx, ry)
                    } else {
                        peer?.sendRemoteTapRatio(rx, ry)
                    }
                }
            )
        }

        // 3. One-Click Quick App Shortcuts (YouTube, Facebook, WhatsApp, Phone Call, etc.)
        QuickAppShortcutsSection(
            hasRemoteAppTarget = hasAppRemoteTarget,
            remoteTargetName = activeRemoteTargetName,
            preferRemoteTarget = preferRemoteShortcutTarget,
            onToggleTarget = { preferRemoteShortcutTarget = !preferRemoteShortcutTarget },
            onLaunchShortcut = { shortcutId ->
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.launchQuickShortcut(shortcutId, preferConnectedRemote = preferRemoteShortcutTarget)
            }
        )

        // 4. Remote Surface Mode Switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                Triple(0, "Remote & Media", Icons.Rounded.SettingsRemote),
                Triple(1, "Touchpad & Mouse", Icons.Rounded.Mouse),
                Triple(2, "Keyboard & Macros", Icons.Rounded.Keyboard)
            ).forEach { (idx, title, icon) ->
                FilterChip(
                    selected = remoteMode == idx,
                    onClick = { remoteMode = idx },
                    leadingIcon = {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    label = { Text(title) },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("bt_remote_mode_$idx")
                )
            }
        }

        if ((remoteMode == 1 || remoteMode == 2) && !macroState.isRecording && !macroState.isRepeating) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = { viewModel.startMacroRecording() },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.FiberManualRecord,
                            contentDescription = null,
                            tint = CrimsonAlert,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("Start Workflow") },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("bt_quick_start_workflow_chip")
                )
                savedMacros.firstOrNull()?.let { latest ->
                    AssistChip(
                        onClick = { viewModel.startMacroRepeatLoop(latest.id) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Repeat,
                                contentDescription = null,
                                tint = NeonCyanAccent,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = {
                            Text(
                                text = "Repeat ${latest.name}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("bt_quick_repeat_latest_chip")
                    )
                }
            }
        }

        // 5. Mode-Specific Remote Surface (Smartly routes Wi-Fi Peer -> BT Peer -> BT HID)
        when (remoteMode) {
            0 -> UniversalDpadAndMediaSection(
                isConnected = hidState.isReadyToSend ||
                    wifiLinkState == WifiLinkState.CONNECTED_CONTROLLER ||
                    peerLinkState == PeerLinkState.CONNECTED_CONTROLLER,
                connectedName = activeRemoteTargetName,
                onDpad = { action ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    when {
                        wifiLinkState == WifiLinkState.CONNECTED_CONTROLLER && wifiRemote != null -> {
                            wifiRemote.sendNavAction(action)
                            viewModel.reportPcStatus("Sent Wi-Fi nav: $action")
                        }
                        peerLinkState == PeerLinkState.CONNECTED_CONTROLLER && peer != null -> {
                            peer.sendNavAction(action)
                            viewModel.reportPcStatus("Sent BT Peer nav: $action")
                        }
                        else -> viewModel.reportPcStatus(pcHid.sendRemoteDpad(action))
                    }
                },
                onConsumer = { action ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    when {
                        wifiLinkState == WifiLinkState.CONNECTED_CONTROLLER && wifiRemote != null -> {
                            if (action in setOf("play_pause", "next", "prev", "stop", "vol_up", "vol_down", "mute")) {
                                wifiRemote.sendRemoteMediaAction(action)
                            } else {
                                wifiRemote.sendNavAction(action)
                            }
                            viewModel.reportPcStatus("Sent Wi-Fi action: $action")
                        }
                        peerLinkState == PeerLinkState.CONNECTED_CONTROLLER && peer != null -> {
                            if (action in setOf("play_pause", "next", "prev", "stop", "vol_up", "vol_down", "mute")) {
                                peer.sendRemoteMediaAction(action)
                            } else {
                                peer.sendNavAction(action)
                            }
                            viewModel.reportPcStatus("Sent BT Peer action: $action")
                        }
                        else -> viewModel.reportPcStatus(pcHid.sendConsumerCommand(action))
                    }
                },
                onSpecialKey = { key ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    when {
                        wifiLinkState == WifiLinkState.CONNECTED_CONTROLLER && wifiRemote != null -> {
                            wifiRemote.sendNavAction(if (key == "ESC") "back" else key.lowercase(Locale.ROOT))
                        }
                        peerLinkState == PeerLinkState.CONNECTED_CONTROLLER && peer != null -> {
                            peer.sendNavAction(if (key == "ESC") "back" else key.lowercase(Locale.ROOT))
                        }
                        else -> viewModel.reportPcStatus(pcHid.sendSpecialKey(key))
                    }
                }
            )

            1 -> TouchpadAndMouseSection(
                hidState = hidState,
                pcHid = pcHid,
                sensitivity = sensitivity,
                onSensitivityChange = { sensitivity = it }
            )

            else -> KeyboardAndMacrosSection(
                pcHid = pcHid,
                wifiRemote = wifiRemote,
                wifiLinkState = wifiLinkState,
                peer = peer,
                peerLinkState = peerLinkState,
                textToType = textToType,
                onTextToTypeChange = { textToType = it },
                customWorkflowCmd = customWorkflowCmd,
                onCustomWorkflowCmdChange = { customWorkflowCmd = it },
                onStatus = { viewModel.reportPcStatus(it) }
            )
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun BluetoothRemoteConnectionCard(
    hidState: PcHidState,
    peer: BluetoothPeerController?,
    discoveredDevices: List<DiscoveredBluetoothDevice>,
    isScanning: Boolean,
    peerStatusNote: String?,
    connectedAudioAddresses: Set<String>,
    connectingAudioAddress: String?,
    peerLinkState: com.example.service.PeerLinkState,
    connectedPeerName: String?,
    onRefresh: () -> Unit,
    onGrantPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onMakeDiscoverable: () -> Unit,
    onScanToggle: () -> Unit,
    onOpenBtSettings: () -> Unit,
    onConnectHost: (String) -> Unit,
    onDisconnectHost: () -> Unit,
    onForceConnectDiscovered: (DiscoveredBluetoothDevice) -> Unit,
    onPairAndConnectDiscovered: (DiscoveredBluetoothDevice) -> Unit,
    onConnectAudio: (String) -> Unit,
    onDisconnectAudio: (String) -> Unit,
    onLinkPeer: (String) -> Unit,
    onDisconnectPeer: () -> Unit
) {
    val isConnected = hidState.connectedHostAddress != null
    val hasAnyActiveLink = isConnected || connectedAudioAddresses.isNotEmpty() ||
        peerLinkState == com.example.service.PeerLinkState.CONNECTED_CONTROLLER
    val activeStatusBanner = when {
        isScanning || connectingAudioAddress != null -> peerStatusNote ?: hidState.statusNote
        hidState.connectingHostAddress != null -> hidState.statusNote
        !peerStatusNote.isNullOrBlank() && (peerStatusNote.contains("Audio", ignoreCase = true) ||
            peerStatusNote.contains("Link MYRA", ignoreCase = true) ||
            peerStatusNote.contains("Pairing", ignoreCase = true) ||
            peerStatusNote.contains("Paired", ignoreCase = true) ||
            peerStatusNote.contains("Force", ignoreCase = true) ||
            peerStatusNote.contains("পেয়ার") ||
            peerStatusNote.contains("ফোর্স") ||
            peerStatusNote.contains("2nd Phone", ignoreCase = true)) -> peerStatusNote
        else -> hidState.statusNote
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        accentColor = if (hasAnyActiveLink) EmeraldReady else VibrantViolet
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                PurpleIconBadge(
                    icon = if (hasAnyActiveLink) Icons.Rounded.BluetoothConnected else Icons.Rounded.Bluetooth,
                    containerColor = if (hasAnyActiveLink) EmeraldReady.copy(alpha = 0.22f) else VibrantViolet.copy(alpha = 0.24f),
                    iconTint = if (hasAnyActiveLink) EmeraldReady else VibrantViolet,
                    size = 42.dp,
                    iconSize = 21.dp
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Bluetooth Remote",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            hidState.connectedHostName != null -> "Active: ${hidState.connectedHostName}"
                            connectedAudioAddresses.isNotEmpty() -> "Audio device active"
                            hidState.isHidRegistered -> "TV, PC, Tablet, Phone & Audio"
                            else -> "Wireless HID & Audio control"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ReadyBadge(
                    text = when {
                        isConnected -> "Connected"
                        connectedAudioAddresses.isNotEmpty() -> "Audio On"
                        hidState.isHidRegistered -> "HID Ready"
                        else -> "Setup"
                    },
                    ready = hasAnyActiveLink || hidState.isHidRegistered
                )
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("bt_remote_refresh_btn")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Bluetooth devices")
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = if (hasAnyActiveLink) {
                EmeraldReady.copy(alpha = 0.12f)
            } else {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
            },
            border = BorderStroke(
                1.dp,
                if (hasAnyActiveLink) EmeraldReady.copy(alpha = 0.35f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
            )
        ) {
            Text(
                text = activeStatusBanner,
                style = MaterialTheme.typography.bodySmall,
                color = if (hasAnyActiveLink) EmeraldReady else MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }

        Spacer(Modifier.height(10.dp))

        if (!hidState.hasBluetoothPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Button(
                onClick = onGrantPermissions,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("pc_grant_bt_button")
            ) {
                Text("Allow Nearby Devices (Bluetooth Remote)")
            }
            Spacer(Modifier.height(8.dp))
        } else if (!hidState.isBluetoothEnabled) {
            Button(
                onClick = onEnableBluetooth,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text("Turn On Bluetooth")
            }
            Spacer(Modifier.height(8.dp))
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (peer != null) {
                    Button(
                        onClick = onScanToggle,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isScanning) MaterialTheme.colorScheme.secondary else VibrantViolet
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("bt_remote_scan_btn")
                    ) {
                        if (isScanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Stop Scan", color = Color.White, maxLines = 1, softWrap = false)
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.BluetoothSearching,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Scan Devices", color = Color.White, maxLines = 1, softWrap = false)
                        }
                    }
                }
                FilledTonalButton(
                    onClick = onMakeDiscoverable,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("pc_discoverable_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Visibility,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Visible", maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = onOpenBtSettings,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("pc_bt_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Open Bluetooth Settings",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Nearby Discovered Devices (Scan & Pair right here)
        if (discoveredDevices.isNotEmpty() || isScanning) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Nearby Devices",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = NeonCyanAccent
                )
                if (isScanning) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                }
            }
            Spacer(Modifier.height(6.dp))
            if (discoveredDevices.isEmpty()) {
                Text(
                    text = "Searching for TVs, Laptops, Tablets, Phones & Speakers...",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = "২টি ফোনে MYRA লিংক করতে 'Force' দিন — পেয়ার লাগবে না (স্পিকার/PC HID-এ প্রয়োজনে ১ বার 'Pair' দিন)।",
                    style = MaterialTheme.typography.labelSmall,
                    color = NeonCyanAccent
                )
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    discoveredDevices.take(6).forEach { dev ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = categoryIcon(dev.category),
                                        contentDescription = dev.kindLabel,
                                        tint = NeonCyanAccent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = dev.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${dev.kindLabel}${if (dev.isBonded) " • Paired" else ""}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(
                                        onClick = { onForceConnectDiscovered(dev) },
                                        colors = ButtonDefaults.buttonColors(containerColor = VibrantViolet),
                                        contentPadding = PaddingValues(horizontal = 12.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text(
                                            text = if (dev.isBonded) "Connect" else "Force",
                                            color = Color.White,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                    if (!dev.isBonded) {
                                        OutlinedButton(
                                            onClick = { onPairAndConnectDiscovered(dev) },
                                            contentPadding = PaddingValues(horizontal = 10.dp),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text("Pair", maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Paired Devices List with Smart Device-Specific Actions
        if (hidState.bondedHosts.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Paired Devices",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                hidState.bondedHosts.forEach { host ->
                    val isHidActive = host.isConnected
                    val isHidConnecting = hidState.connectingHostAddress == host.address
                    val isAudioActive = host.address in connectedAudioAddresses
                    val isAudioConnecting = connectingAudioAddress == host.address
                    val isPeerActive = (peerLinkState == com.example.service.PeerLinkState.CONNECTED_CONTROLLER ||
                        peerLinkState == com.example.service.PeerLinkState.CONNECTED_RECEIVER) &&
                        connectedPeerName.equals(host.name, ignoreCase = true)
                    val rowActive = isHidActive || isAudioActive || isPeerActive

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = if (rowActive) {
                            EmeraldReady.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (rowActive) EmeraldReady.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = categoryIcon(host.category),
                                    contentDescription = host.kindLabel,
                                    tint = if (rowActive) EmeraldReady else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = host.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = when {
                                            isHidActive -> "${host.kindLabel} • Remote Connected"
                                            isAudioActive -> "${host.kindLabel} • Audio Connected"
                                            isPeerActive -> "${host.kindLabel} • MYRA Linked"
                                            isHidConnecting || isAudioConnecting -> "${host.kindLabel} • Connecting..."
                                            else -> host.kindLabel
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (rowActive) EmeraldReady else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                when (host.category) {
                                    "audio" -> {
                                        Button(
                                            onClick = {
                                                if (isAudioActive) onDisconnectAudio(host.address) else onConnectAudio(host.address)
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (isAudioActive) CrimsonAlert.copy(alpha = 0.85f) else VibrantViolet
                                            ),
                                            contentPadding = PaddingValues(horizontal = 12.dp),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            if (isAudioConnecting) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(15.dp),
                                                    strokeWidth = 2.dp,
                                                    color = Color.White
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text("Linking", color = Color.White, maxLines = 1, softWrap = false)
                                            } else {
                                                Text(
                                                    text = if (isAudioActive) "Disconnect" else "Connect Audio",
                                                    color = Color.White,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                    "phone" -> {
                                        if (peer != null) {
                                            OutlinedButton(
                                                onClick = {
                                                    if (isPeerActive) onDisconnectPeer() else onLinkPeer(host.address)
                                                },
                                                contentPadding = PaddingValues(horizontal = 10.dp),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Text(
                                                    text = if (isPeerActive) "Unlink" else "MYRA",
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                        Button(
                                            onClick = {
                                                if (isHidActive) onDisconnectHost() else onConnectHost(host.address)
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (isHidActive) CrimsonAlert.copy(alpha = 0.85f) else VibrantViolet
                                            ),
                                            contentPadding = PaddingValues(horizontal = 12.dp),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            if (isHidConnecting) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(15.dp),
                                                    strokeWidth = 2.dp,
                                                    color = Color.White
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text("Wait", color = Color.White, maxLines = 1, softWrap = false)
                                            } else {
                                                Text(
                                                    text = if (isHidActive) "Disconnect" else "Remote",
                                                    color = Color.White,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                    else -> {
                                        if (host.category == "tv" && peer != null && !isHidActive) {
                                            OutlinedButton(
                                                onClick = {
                                                    if (isAudioActive) onDisconnectAudio(host.address) else onConnectAudio(host.address)
                                                },
                                                contentPadding = PaddingValues(horizontal = 10.dp),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Text(
                                                    text = if (isAudioActive) "Stop" else "Audio",
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                        Button(
                                            onClick = {
                                                if (isHidActive) onDisconnectHost() else onConnectHost(host.address)
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (isHidActive) CrimsonAlert.copy(alpha = 0.85f) else VibrantViolet
                                            ),
                                            contentPadding = PaddingValues(horizontal = 14.dp),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            if (isHidConnecting) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(15.dp),
                                                    strokeWidth = 2.dp,
                                                    color = Color.White
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text("Wait", color = Color.White, maxLines = 1, softWrap = false)
                                            } else {
                                                Text(
                                                    text = if (isHidActive) "Disconnect" else "Connect",
                                                    color = Color.White,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (hidState.usbHidAvailable) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Usb,
                    contentDescription = null,
                    tint = EmeraldReady,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "USB Cable HID (/dev/hidg0) Active",
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldReady
                )
            }
        }
    }
}

@Composable
internal fun WifiLanConnectionCard(
    linkState: WifiLinkState,
    isOnWifi: Boolean,
    localWifiIp: String?,
    isScanning: Boolean,
    discoveredDevices: List<WifiDiscoveredDevice>,
    connectedDevice: WifiDiscoveredDevice?,
    statusNote: String?,
    onRefresh: () -> Unit,
    onScanToggle: () -> Unit,
    onToggleReceiver: () -> Unit,
    onConnectDevice: (WifiDiscoveredDevice) -> Unit,
    onDisconnect: () -> Unit
) {
    val isConnected = linkState == WifiLinkState.CONNECTED_CONTROLLER ||
        linkState == WifiLinkState.CONNECTED_RECEIVER ||
        linkState == WifiLinkState.CONNECTED_CAST_TV
    val isListening = linkState == WifiLinkState.LISTENING_RECEIVER

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        accentColor = if (isConnected) EmeraldReady else NeonCyanAccent
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                PurpleIconBadge(
                    icon = Icons.Rounded.Wifi,
                    containerColor = if (isConnected) EmeraldReady.copy(alpha = 0.22f) else NeonCyanAccent.copy(alpha = 0.18f),
                    iconTint = if (isConnected) EmeraldReady else NeonCyanAccent,
                    size = 42.dp,
                    iconSize = 21.dp
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Same-Wi-Fi Devices",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            isConnected && connectedDevice != null -> "Linked: ${connectedDevice.name} (${connectedDevice.hostAddress})"
                            isListening -> "Wi-Fi Receiver listening on $localWifiIp"
                            isOnWifi && !localWifiIp.isNullOrBlank() -> "LAN IP: $localWifiIp • Tap Scan Wi-Fi"
                            else -> "Connect to Wi-Fi to discover local devices"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ReadyBadge(
                    text = when {
                        isConnected -> "Linked"
                        isListening -> "Host On"
                        isOnWifi -> "Wi-Fi"
                        else -> "Offline"
                    },
                    ready = isConnected || isListening || isOnWifi
                )
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("wifi_remote_refresh_btn")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Wi-Fi status")
                }
            }
        }

        if (!statusNote.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = if (isConnected) {
                    EmeraldReady.copy(alpha = 0.12f)
                } else {
                    NeonCyanAccent.copy(alpha = 0.10f)
                },
                border = BorderStroke(
                    1.dp,
                    if (isConnected) EmeraldReady.copy(alpha = 0.35f) else NeonCyanAccent.copy(alpha = 0.24f)
                )
            ) {
                Text(
                    text = statusNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isConnected) EmeraldReady else NeonCyanAccent,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onScanToggle,
                enabled = isOnWifi,
                contentPadding = PaddingValues(horizontal = 12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isScanning) MaterialTheme.colorScheme.secondary else VibrantViolet
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("wifi_remote_scan_btn")
            ) {
                if (isScanning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Stop", color = Color.White, maxLines = 1, softWrap = false)
                } else {
                    Icon(
                        imageVector = Icons.Rounded.WifiFind,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Scan Wi-Fi", color = Color.White, maxLines = 1, softWrap = false)
                }
            }

            if (isConnected) {
                OutlinedButton(
                    onClick = onDisconnect,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("wifi_remote_disconnect_btn")
                ) {
                    Text("Disconnect", maxLines = 1, softWrap = false)
                }
            } else {
                FilledTonalButton(
                    onClick = onToggleReceiver,
                    enabled = isOnWifi,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("wifi_remote_receiver_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Smartphone,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isListening) "Stop Host" else "Wi-Fi Receiver",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (discoveredDevices.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Devices Found on Same Wi-Fi",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = NeonCyanAccent
            )
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                discoveredDevices.take(8).forEach { dev ->
                    val rowConnected = isConnected && connectedDevice?.id == dev.id
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = if (rowConnected) {
                            EmeraldReady.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.62f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (rowConnected) EmeraldReady.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.42f)
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = wifiCategoryIcon(dev.category),
                                    contentDescription = dev.kindLabel,
                                    tint = if (rowConnected) EmeraldReady else NeonCyanAccent,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = dev.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${dev.kindLabel} • ${dev.hostAddress} (${dev.protocolTag})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (rowConnected) EmeraldReady else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    if (rowConnected) onDisconnect() else onConnectDevice(dev)
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (rowConnected) CrimsonAlert.copy(alpha = 0.85f) else VibrantViolet
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("wifi_connect_${dev.hostAddress}")
                            ) {
                                Text(
                                    text = if (rowConnected) "Disconnect" else "Connect",
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LiveRemoteScreenMirrorCard(
    isLinkedController: Boolean,
    deviceName: String?,
    transportLabel: String,
    screenBitmap: Bitmap?,
    updatedAtMs: Long,
    isMirrorActive: Boolean,
    onToggleMirror: (Boolean) -> Unit,
    onCaptureOnce: () -> Unit,
    onTapNormalized: (Float, Float) -> Unit
) {
    val scope = rememberCoroutineScope()
    val updatedTimeText = remember(updatedAtMs) {
        if (updatedAtMs > 0L) {
            SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(updatedAtMs))
        } else {
            null
        }
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        accentColor = if (isMirrorActive) EmeraldReady else NeonCyanAccent
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                PurpleIconBadge(
                    icon = Icons.Rounded.Visibility,
                    containerColor = if (isMirrorActive) EmeraldReady.copy(alpha = 0.22f) else NeonCyanAccent.copy(alpha = 0.18f),
                    iconTint = if (isMirrorActive) EmeraldReady else NeonCyanAccent,
                    size = 42.dp,
                    iconSize = 21.dp
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Connected Screen Preview",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            !isLinkedController -> "Link a 2nd MYRA phone to view its screen every 3.5s"
                            updatedTimeText != null -> "$transportLabel • ${deviceName ?: "Phone"} • Updated $updatedTimeText"
                            isMirrorActive -> "Auto-capturing every 3.5s from ${deviceName ?: "Phone"}..."
                            else -> "Tap Start 3.5s View to see ${deviceName ?: "connected device"} screen"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isMirrorActive) EmeraldReady else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            ReadyBadge(
                text = when {
                    isMirrorActive -> "3.5s Live"
                    isLinkedController -> transportLabel
                    else -> "Standby"
                },
                ready = isMirrorActive || isLinkedController
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = { onToggleMirror(!isMirrorActive) },
                enabled = isLinkedController,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isMirrorActive) CrimsonAlert.copy(alpha = 0.88f) else VibrantViolet
                ),
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("remote_screen_mirror_toggle_btn")
            ) {
                Icon(
                    imageVector = if (isMirrorActive) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isMirrorActive) "Stop 3.5s View" else "Start 3.5s View",
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false
                )
            }
            FilledTonalIconButton(
                onClick = onCaptureOnce,
                enabled = isLinkedController,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("remote_screen_capture_once_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Capture connected screen screenshot now"
                )
            }
        }

        if (screenBitmap != null) {
            val bmpRatio = (screenBitmap.width.toFloat() / screenBitmap.height.coerceAtLeast(1).toFloat())
                .coerceIn(0.36f, 2.2f)
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Black,
                    border = BorderStroke(1.5.dp, NeonCyanAccent.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .aspectRatio(bmpRatio, matchHeightConstraintsFirst = true)
                        .clip(RoundedCornerShape(16.dp))
                        .pointerInput(isLinkedController, screenBitmap) {
                            detectTapGestures { offset ->
                                if (isLinkedController && size.width > 0 && size.height > 0) {
                                    val rx = (offset.x / size.width.toFloat()).coerceIn(0.02f, 0.98f)
                                    val ry = (offset.y / size.height.toFloat()).coerceIn(0.02f, 0.98f)
                                    onTapNormalized(rx, ry)
                                    scope.launch {
                                        delay(700L)
                                        onCaptureOnce()
                                    }
                                }
                            }
                        }
                        .testTag("remote_screen_preview_image")
                ) {
                    Image(
                        bitmap = screenBitmap.asImageBitmap(),
                        contentDescription = "Live screenshot of connected device screen",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Tap anywhere on the preview above to tap that spot on ${deviceName ?: "the connected phone"}.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else if (isLinkedController) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Ensure MYRA Accessibility Service (or Screen Share) is enabled on ${deviceName ?: "the 2nd phone"} so MYRA can capture a screenshot every 3.5 seconds.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private data class QuickAppShortcutSpec(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val accent: Color,
    val testTag: String
)

@Composable
private fun QuickAppShortcutsSection(
    hasRemoteAppTarget: Boolean,
    remoteTargetName: String?,
    preferRemoteTarget: Boolean,
    onToggleTarget: () -> Unit,
    onLaunchShortcut: (String) -> Unit
) {
    val shortcuts = remember {
        listOf(
            QuickAppShortcutSpec("youtube", "YouTube", Icons.Rounded.PlayCircle, Color(0xFFFF3D57), "bt_shortcut_youtube"),
            QuickAppShortcutSpec("facebook", "Facebook", Icons.Rounded.Public, Color(0xFF3B82F6), "bt_shortcut_facebook"),
            QuickAppShortcutSpec("whatsapp", "WhatsApp", Icons.Rounded.Chat, Color(0xFF22C55E), "bt_shortcut_whatsapp"),
            QuickAppShortcutSpec("phone", "Phone Call", Icons.Rounded.Call, Color(0xFF14B8A6), "bt_shortcut_phone"),
            QuickAppShortcutSpec("chrome", "Chrome", Icons.Rounded.Language, Color(0xFFF59E0B), "bt_shortcut_chrome"),
            QuickAppShortcutSpec("messenger", "Messenger", Icons.Rounded.Forum, Color(0xFF8B5CF6), "bt_shortcut_messenger"),
            QuickAppShortcutSpec("camera", "Camera", Icons.Rounded.CameraAlt, Color(0xFF06B6D4), "bt_shortcut_camera"),
            QuickAppShortcutSpec("settings", "Settings", Icons.Rounded.Settings, Color(0xFF94A3B8), "bt_shortcut_settings")
        )
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        accentColor = VibrantViolet
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Quick App Shortcuts (1-Tap)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = when {
                        preferRemoteTarget && hasRemoteAppTarget && remoteTargetName != null ->
                            "Opening on connected device: $remoteTargetName"
                        preferRemoteTarget ->
                            "Remote mode: connect a device above to open apps there"
                        else ->
                            "Local mode: opening on this phone"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (preferRemoteTarget && hasRemoteAppTarget) {
                        EmeraldReady
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            AssistChip(
                onClick = onToggleTarget,
                label = {
                    Text(
                        text = if (preferRemoteTarget) "Remote" else "This Phone",
                        maxLines = 1,
                        softWrap = false
                    )
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("bt_shortcut_target_toggle")
            )
        }

        Spacer(Modifier.height(10.dp))

        shortcuts.chunked(4).forEachIndexed { rowIdx, rowItems ->
            if (rowIdx > 0) Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowItems.forEach { item ->
                    Surface(
                        onClick = { onLaunchShortcut(item.id) },
                        shape = RoundedCornerShape(14.dp),
                        color = item.accent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, item.accent.copy(alpha = 0.42f)),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 64.dp)
                            .testTag(item.testTag)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = "Open ${item.label}",
                                tint = item.accent,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UniversalDpadAndMediaSection(
    isConnected: Boolean,
    connectedName: String?,
    onDpad: (String) -> Unit,
    onConsumer: (String) -> Unit,
    onSpecialKey: (String) -> Unit
) {
    // 1. Sleek Ergonomic Remote Deck (Power, Nav, Cosmic Circular D-Pad)
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        accentColor = if (isConnected) NeonCyanAccent else MaterialTheme.colorScheme.outline
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Smart Remote Console",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (connectedName != null) {
                        "Controlling $connectedName"
                    } else {
                        "TV, Tablet, Phone & PC navigation"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            // Power / Sleep Button
            FilledTonalIconButton(
                onClick = { onConsumer("power") },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("bt_remote_power_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.PowerSettingsNew,
                    contentDescription = "Power or Sleep",
                    tint = CrimsonAlert
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Top Navigation Strip: Back, Home, Menu, Search
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RemotePillButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                label = "Back",
                onClick = { onConsumer("back") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("bt_remote_back_btn")
            )
            RemotePillButton(
                icon = Icons.Rounded.Home,
                label = "Home",
                onClick = { onConsumer("home") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("bt_remote_home_btn")
            )
            RemotePillButton(
                icon = Icons.Rounded.Menu,
                label = "Menu",
                onClick = { onConsumer("menu") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("bt_remote_menu_btn")
            )
            RemotePillButton(
                icon = Icons.Rounded.Search,
                label = "Find",
                onClick = { onConsumer("search") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("bt_remote_search_btn")
            )
        }

        Spacer(Modifier.height(18.dp))

        // Cosmic Circular D-Pad Centerpiece
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier.size(236.dp),
                shape = CircleShape,
                color = Color.Transparent,
                border = BorderStroke(
                    width = 1.5.dp,
                    brush = Brush.linearGradient(
                        if (isConnected) {
                            listOf(NeonCyanAccent.copy(alpha = 0.7f), VibrantViolet.copy(alpha = 0.75f))
                        } else {
                            listOf(
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                            )
                        }
                    )
                ),
                shadowElevation = 6.dp
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(ObsidianContainerHigh, ObsidianContainer)
                            )
                        )
                        .padding(14.dp)
                ) {
                    // UP
                    DpadArrowButton(
                        icon = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = "Navigate Up",
                        onClick = { onDpad("up") },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .testTag("bt_remote_up_btn")
                    )
                    // LEFT
                    DpadArrowButton(
                        icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = "Navigate Left",
                        onClick = { onDpad("left") },
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .testTag("bt_remote_left_btn")
                    )
                    // RIGHT
                    DpadArrowButton(
                        icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Navigate Right",
                        onClick = { onDpad("right") },
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .testTag("bt_remote_right_btn")
                    )
                    // DOWN
                    DpadArrowButton(
                        icon = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Navigate Down",
                        onClick = { onDpad("down") },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .testTag("bt_remote_down_btn")
                    )
                    // CENTER OK / ENTER
                    Surface(
                        onClick = { onDpad("ok") },
                        shape = CircleShape,
                        color = Color.Transparent,
                        border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.28f)),
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .size(82.dp)
                            .align(Alignment.Center)
                            .testTag("bt_remote_ok_btn")
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(listOf(VibrantViolet, VioletDeep))
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "OK",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Quick Utility Row below D-Pad (Esc, Page Up, Page Down, Camera Shutter)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AssistChip(
                onClick = { onSpecialKey("ESC") },
                label = { Text("ESC") },
                modifier = Modifier.heightIn(min = 48.dp)
            )
            AssistChip(
                onClick = { onDpad("page_up") },
                label = { Text("Page Up") },
                modifier = Modifier.heightIn(min = 48.dp)
            )
            AssistChip(
                onClick = { onDpad("page_down") },
                label = { Text("Page Down") },
                modifier = Modifier.heightIn(min = 48.dp)
            )
            AssistChip(
                onClick = { onConsumer("camera_shutter") },
                leadingIcon = {
                    Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = { Text("Camera Shutter") },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("bt_remote_shutter_btn")
            )
            AssistChip(
                onClick = { onSpecialKey("F11") },
                leadingIcon = {
                    Icon(Icons.Rounded.Fullscreen, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = { Text("Fullscreen") },
                modifier = Modifier.heightIn(min = 48.dp)
            )
        }
    }

    // 2. Media & Volume Console
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "Media & Volume Controls",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(10.dp))

        // Transport Deck: Prev | Play/Pause | Next | Stop
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = { onConsumer("prev") },
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .testTag("bt_media_prev_btn")
            ) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous Track")
            }
            Button(
                onClick = { onConsumer("play_pause") },
                colors = ButtonDefaults.buttonColors(containerColor = VibrantViolet),
                modifier = Modifier
                    .weight(1.5f)
                    .height(52.dp)
                    .testTag("bt_media_play_pause_btn")
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Play or Pause", tint = Color.White)
                Spacer(Modifier.width(4.dp))
                Text("Play / Pause", color = Color.White)
            }
            FilledTonalButton(
                onClick = { onConsumer("next") },
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .testTag("bt_media_next_btn")
            ) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Next Track")
            }
            OutlinedButton(
                onClick = { onConsumer("stop") },
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier
                    .size(52.dp)
                    .testTag("bt_media_stop_btn")
            ) {
                Icon(Icons.Rounded.Stop, contentDescription = "Stop Media")
            }
        }

        Spacer(Modifier.height(10.dp))

        // Volume Bar: Vol - | Mute | Vol +
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = { onConsumer("vol_down") },
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("bt_vol_down_btn")
            ) {
                Icon(Icons.AutoMirrored.Rounded.VolumeDown, contentDescription = "Volume Down")
                Spacer(Modifier.width(4.dp))
                Text("Vol -")
            }
            OutlinedButton(
                onClick = { onConsumer("mute") },
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("bt_vol_mute_btn")
            ) {
                Icon(Icons.AutoMirrored.Rounded.VolumeOff, contentDescription = "Mute")
                Spacer(Modifier.width(4.dp))
                Text("Mute")
            }
            FilledTonalButton(
                onClick = { onConsumer("vol_up") },
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("bt_vol_up_btn")
            ) {
                Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Volume Up")
                Spacer(Modifier.width(4.dp))
                Text("Vol +")
            }
        }
    }
}

@Composable
private fun TouchpadAndMouseSection(
    hidState: PcHidState,
    pcHid: PcHidController,
    sensitivity: Float,
    onSensitivityChange: (Float) -> Unit
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Mouse,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Text("Wireless Trackpad & Mouse", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                text = if (hidState.isReadyToSend) hidState.activeTransport else "Disconnected",
                style = MaterialTheme.typography.labelSmall,
                color = if (hidState.isReadyToSend) EmeraldReady else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(10.dp))

        var remX by remember { mutableFloatStateOf(0f) }
        var remY by remember { mutableFloatStateOf(0f) }
        var remScroll by remember { mutableFloatStateOf(0f) }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Main Trackpad Surface
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(18.dp))
                    .pointerInput(hidState.isReadyToSend, sensitivity) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            remX += dragAmount.x * sensitivity
                            remY += dragAmount.y * sensitivity
                            val dx = remX.roundToInt()
                            val dy = remY.roundToInt()
                            if (dx != 0 || dy != 0) {
                                remX -= dx
                                remY -= dy
                                pcHid.moveCursor(dx, dy)
                            }
                        }
                    }
                    .pointerInput(hidState.isReadyToSend) {
                        detectTapGestures(
                            onTap = { pcHid.clickMouse(PcHidController.MOUSE_LEFT) },
                            onDoubleTap = { pcHid.doubleClickLeft() }
                        )
                    }
                    .testTag("pc_touchpad"),
                shape = RoundedCornerShape(18.dp),
                color = ObsidianContainer.copy(alpha = 0.85f),
                border = BorderStroke(
                    1.2.dp,
                    if (hidState.isReadyToSend) {
                        NeonCyanAccent.copy(alpha = 0.65f)
                    } else {
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                    }
                )
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TouchApp,
                            contentDescription = "Wireless Touchpad Area",
                            tint = if (hidState.isReadyToSend) NeonCyanAccent else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (hidState.isReadyToSend) {
                                "Slide to move cursor • Tap = Click • Double-tap = Open"
                            } else {
                                "Connect a PC, Tablet, or TV above to use Trackpad"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Dedicated Vertical Scroll Strip
            Surface(
                modifier = Modifier
                    .width(52.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(18.dp))
                    .pointerInput(hidState.isReadyToSend) {
                        detectVerticalDragGestures { change, dragAmount ->
                            change.consume()
                            remScroll += (-dragAmount / 18f)
                            val wheelSteps = remScroll.roundToInt()
                            if (wheelSteps != 0) {
                                remScroll -= wheelSteps
                                pcHid.scrollWheel(wheelSteps)
                            }
                        }
                    }
                    .testTag("bt_scroll_strip"),
                shape = RoundedCornerShape(18.dp),
                color = ObsidianContainerHigh.copy(alpha = 0.8f),
                border = BorderStroke(1.dp, VibrantViolet.copy(alpha = 0.4f))
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SwapVert,
                        contentDescription = "Scroll Strip",
                        tint = VibrantViolet,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Scroll",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { pcHid.clickMouse(PcHidController.MOUSE_LEFT) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("pc_left_click_button")
            ) {
                Text("Left Click")
            }
            FilledTonalButton(
                onClick = { pcHid.clickMouse(PcHidController.MOUSE_MIDDLE) },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Mid")
            }
            OutlinedButton(
                onClick = { pcHid.clickMouse(PcHidController.MOUSE_RIGHT) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("pc_right_click_button")
            ) {
                Text("Right Click")
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AssistChip(
                onClick = { pcHid.sendShortcut("copy") },
                label = { Text("Copy (Ctrl+C)") },
                modifier = Modifier.heightIn(min = 48.dp)
            )
            AssistChip(
                onClick = { pcHid.sendShortcut("paste") },
                label = { Text("Paste (Ctrl+V)") },
                modifier = Modifier.heightIn(min = 48.dp)
            )
            AssistChip(
                onClick = { pcHid.sendShortcut("select_all") },
                label = { Text("Select All") },
                modifier = Modifier.heightIn(min = 48.dp)
            )
            AssistChip(
                onClick = { pcHid.sendSpecialKey("ENTER") },
                label = { Text("Enter") },
                modifier = Modifier.heightIn(min = 48.dp)
            )
            AssistChip(
                onClick = { pcHid.sendSpecialKey("TAB") },
                label = { Text("Tab") },
                modifier = Modifier.heightIn(min = 48.dp)
            )
            AssistChip(
                onClick = { pcHid.sendShortcut("alt_tab") },
                label = { Text("Alt+Tab") },
                modifier = Modifier.heightIn(min = 48.dp)
            )
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = "Cursor Speed (${String.format(Locale.US, "%.1fx", sensitivity)})",
            style = MaterialTheme.typography.labelMedium
        )
        Slider(
            value = sensitivity,
            onValueChange = onSensitivityChange,
            valueRange = 0.6f..3.5f
        )
    }
}

@Composable
private fun KeyboardAndMacrosSection(
    pcHid: PcHidController,
    wifiRemote: WifiLanRemoteController?,
    wifiLinkState: WifiLinkState,
    peer: BluetoothPeerController?,
    peerLinkState: PeerLinkState,
    textToType: String,
    onTextToTypeChange: (String) -> Unit,
    customWorkflowCmd: String,
    onCustomWorkflowCmdChange: (String) -> Unit,
    onStatus: (String) -> Unit
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.Keyboard,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(8.dp))
            Text("Wireless Keyboard & Shortcuts", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { onStatus(pcHid.sendShortcut("copy")) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("pc_copy_button")
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Copy")
            }
            Button(
                onClick = { onStatus(pcHid.sendShortcut("paste")) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("pc_paste_button")
            ) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Paste")
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "cut" to "Cut (Ctrl+X)",
                "select_all" to "Select All",
                "undo" to "Undo (Ctrl+Z)",
                "save" to "Save (Ctrl+S)",
                "alt_tab" to "Alt+Tab",
                "win_run" to "Win+R",
                "desktop" to "Desktop",
                "close_tab" to "Close Tab"
            ).forEach { (id, label) ->
                AssistChip(
                    onClick = { onStatus(pcHid.sendShortcut(id)) },
                    label = { Text(label) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }

        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("ENTER", "BACKSPACE", "TAB", "ESC", "SPACE", "WIN", "F5", "F11").forEach { key ->
                AssistChip(
                    onClick = { onStatus(pcHid.sendSpecialKey(key)) },
                    label = { Text(key) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = textToType,
            onValueChange = onTextToTypeChange,
            label = { Text("Type directly on connected device") },
            placeholder = { Text("Search TV, write URL, or type message...") },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pc_type_input")
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    when {
                        wifiLinkState == WifiLinkState.CONNECTED_CONTROLLER && wifiRemote != null -> {
                            wifiRemote.sendTypeText(textToType)
                            onStatus("Sent text over Wi-Fi")
                        }
                        peerLinkState == PeerLinkState.CONNECTED_CONTROLLER && peer != null -> {
                            peer.sendTypeText(textToType)
                            onStatus("Sent text over Bluetooth Peer")
                        }
                        else -> onStatus(pcHid.typeText(textToType, pressEnterAfter = false))
                    }
                    onTextToTypeChange("")
                },
                enabled = textToType.isNotEmpty(),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("pc_type_send_button")
            ) {
                Text("Type Text")
            }
            OutlinedButton(
                onClick = {
                    onStatus(pcHid.typeText(textToType, pressEnterAfter = true))
                    onTextToTypeChange("")
                },
                enabled = textToType.isNotEmpty(),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
            ) {
                Text("Type + Enter")
            }
        }
    }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.Computer,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(8.dp))
            Text("PC Quick Workflows", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "copy_switch_paste" to "Copy -> Alt+Tab -> Paste",
                "select_all_copy" to "Select All & Copy",
                "open_notepad" to "Open Notepad",
                "open_calc" to "Open Calculator",
                "open_youtube" to "Open YouTube",
                "open_cmd" to "Open Terminal",
                "lock_pc" to "Lock PC"
            ).forEach { (id, label) ->
                AssistChip(
                    onClick = { onStatus(pcHid.runPcPresetWorkflow(id)) },
                    label = { Text(label) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = customWorkflowCmd,
            onValueChange = onCustomWorkflowCmdChange,
            label = { Text("Launch App, Command, or URL (Win+R)") },
            placeholder = { Text("e.g. chrome, excel, https://google.com") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pc_workflow_run_input")
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { onStatus(pcHid.runPcLaunchWorkflow(customWorkflowCmd)) },
            enabled = customWorkflowCmd.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("pc_workflow_run_button")
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("Run Workflow on PC")
        }
    }
}

@Composable
private fun DpadArrowButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = modifier.size(56.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(30.dp)
            )
        }
    }
}

@Composable
private fun RemotePillButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        modifier = modifier.height(50.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

private fun categoryIcon(category: String): ImageVector {
    return when (category) {
        "tv" -> Icons.Rounded.Tv
        "computer" -> Icons.Rounded.Computer
        "phone" -> Icons.Rounded.Smartphone
        "audio" -> Icons.Rounded.Headphones
        "wearable" -> Icons.Rounded.Watch
        else -> Icons.Rounded.Bluetooth
    }
}

private fun wifiCategoryIcon(category: String): ImageVector {
    return when (category) {
        "myra_peer" -> Icons.Rounded.Smartphone
        "cast_tv", "android_tv" -> Icons.Rounded.Tv
        "pc_web" -> Icons.Rounded.Computer
        else -> Icons.Rounded.Router
    }
}
