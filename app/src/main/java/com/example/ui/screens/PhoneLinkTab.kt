package com.example.ui.screens

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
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
import com.example.service.PeerLinkState
import com.example.service.WifiDiscoveredDevice
import com.example.service.WifiLinkState
import com.example.ui.components.GlassCard
import com.example.ui.components.PurpleIconBadge
import com.example.ui.components.ReadyBadge
import com.example.ui.theme.EmeraldReady
import com.example.ui.theme.NeonCyanAccent
import com.example.ui.theme.VibrantViolet
import com.example.viewmodel.ControlAutomationViewModel

@Composable
fun PhoneLinkTab(viewModel: ControlAutomationViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val peer = viewModel.bluetoothPeer
    val wifiRemote = viewModel.wifiRemote

    if (peer == null) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                "Bluetooth Phone-to-Phone Link unavailable in preview context.",
                style = MaterialTheme.typography.bodyMedium
            )
        }
        return
    }

    val linkState by peer.linkState.collectAsStateWithLifecycle()
    val connectedPeerName by peer.connectedPeerName.collectAsStateWithLifecycle()
    val pairedDevices by peer.pairedDevices.collectAsStateWithLifecycle()
    val discoveredDevices by peer.discoveredDevices.collectAsStateWithLifecycle()
    val isScanning by peer.isScanning.collectAsStateWithLifecycle()
    val statusNote by peer.statusNote.collectAsStateWithLifecycle()
    val lastRemoteActivity by peer.lastRemoteActivity.collectAsStateWithLifecycle()
    val connectedAudioAddresses by peer.connectedAudioAddresses.collectAsStateWithLifecycle()
    val connectingAudioAddress by peer.connectingAudioAddress.collectAsStateWithLifecycle()
    val btScreenBitmap by peer.remoteScreenBitmap.collectAsStateWithLifecycle()
    val btScreenUpdatedAtMs by peer.remoteScreenUpdatedAtMs.collectAsStateWithLifecycle()
    val btScreenMirrorActive by peer.isScreenMirrorActive.collectAsStateWithLifecycle()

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

    var youtubeQuery by remember { mutableStateOf("") }
    var callTarget by remember { mutableStateOf("") }
    var remoteAppQuery by remember { mutableStateOf("") }
    var remoteSpeakText by remember { mutableStateOf("") }
    var includeKeysInSync by remember { mutableStateOf(true) }

    val btMultiPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        peer.refreshPairedDevices()
    }

    val enableBtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        peer.refreshPairedDevices()
    }

    DisposableEffect(lifecycleOwner, peer, wifiRemote) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                peer.refreshPairedDevices()
                wifiRemote?.refreshNetworkInfo()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            peer.stopNearbyScan()
            wifiRemote?.stopWifiScan()
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val useWifiRemote = wifiRemote != null && (
        wifiLinkState == WifiLinkState.CONNECTED_CONTROLLER ||
            wifiLinkState == WifiLinkState.CONNECTED_CAST_TV
        )
    val isConnected = linkState == PeerLinkState.CONNECTED_CONTROLLER ||
        linkState == PeerLinkState.CONNECTED_RECEIVER
    val hasConnectPerm = peer.hasBluetoothPermission()
    val hasScanPerm = peer.hasScanPermission()
    val btOn = peer.isBluetoothEnabled()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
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
                onConnectDevice = { dev -> wifiRemote.connectToDevice(dev) },
                onDisconnect = { wifiRemote.disconnect() }
            )
        }

        // 1. Bluetooth Link & Receiver Mode Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            accentColor = if (isConnected) EmeraldReady else VibrantViolet
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    PurpleIconBadge(
                        icon = if (isConnected) Icons.Rounded.BluetoothConnected else Icons.Rounded.Bluetooth,
                        containerColor = if (isConnected) EmeraldReady.copy(alpha = 0.22f) else VibrantViolet.copy(alpha = 0.24f),
                        iconTint = if (isConnected) EmeraldReady else VibrantViolet,
                        size = 44.dp,
                        iconSize = 22.dp
                    )
                    Column {
                        Text(
                            text = "MYRA Bluetooth & Phone Link",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = when (linkState) {
                                PeerLinkState.CONNECTED_CONTROLLER -> "Controlling: ${connectedPeerName ?: "Remote Phone"}"
                                PeerLinkState.CONNECTED_RECEIVER -> "Receiver linked with: ${connectedPeerName ?: "Main Phone"}"
                                PeerLinkState.LISTENING_RECEIVER -> "Receiver Active — Waiting for connection..."
                                PeerLinkState.CONNECTING -> "Connecting via Bluetooth..."
                                PeerLinkState.DISCONNECTED -> "পেয়ার ছাড়াই Force Link করুন, বা স্পিকার/Wi-Fi কানেক্ট করুন"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                ReadyBadge(
                    text = if (isConnected) "Linked" else if (linkState == PeerLinkState.LISTENING_RECEIVER) "Listening" else "Ready",
                    ready = isConnected || linkState == PeerLinkState.LISTENING_RECEIVER
                )
            }

            if (!statusNote.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = statusNote.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            if (!lastRemoteActivity.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = lastRemoteActivity.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    color = NeonCyanAccent
                )
            }

            Spacer(Modifier.height(10.dp))

            if (!hasConnectPerm || !hasScanPerm) {
                Button(
                    onClick = { btMultiPermLauncher.launch(peer.requiredRuntimePermissions()) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("peer_grant_bt_btn")
                ) {
                    Text("Grant Nearby Devices / Bluetooth Permissions")
                }
            } else if (!btOn) {
                Button(
                    onClick = {
                        enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("peer_enable_bt_btn")
                ) {
                    Text("Turn On Bluetooth")
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (linkState == PeerLinkState.LISTENING_RECEIVER || isConnected) {
                        OutlinedButton(
                            onClick = { peer.disconnect() },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("peer_disconnect_btn")
                        ) {
                            Text(if (linkState == PeerLinkState.LISTENING_RECEIVER) "Stop Receiver" else "Disconnect")
                        }
                    } else {
                        Button(
                            onClick = { peer.startReceiverServer() },
                            colors = ButtonDefaults.buttonColors(containerColor = VibrantViolet),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("peer_start_receiver_btn")
                        ) {
                            Icon(Icons.Rounded.Smartphone, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "2nd Phone Mode",
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            enableBtLauncher.launch(peer.buildDiscoverableIntent(180))
                        },
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("peer_visible_btn")
                    ) {
                        Icon(Icons.Rounded.Visibility, contentDescription = "Make Visible", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Visible", maxLines = 1, softWrap = false)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (isScanning) peer.stopNearbyScan() else peer.startNearbyScan()
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("peer_scan_btn")
                    ) {
                        if (isScanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Stop Scan", maxLines = 1, softWrap = false)
                        } else {
                            Icon(Icons.Rounded.BluetoothSearching, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Scan Nearby",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                        },
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("BT Settings", maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        // 2. Nearby Discovered Devices (In-App Pairing)
        if (discoveredDevices.isNotEmpty() || isScanning) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Nearby Devices Found", style = MaterialTheme.typography.titleMedium)
                    if (isScanning) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (discoveredDevices.isEmpty()) {
                    Text(
                        text = "Searching for phones, speakers, headsets, TVs, and PCs nearby...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "টিপস: ২টি ফোনে MYRA লিংক বা Wi-Fi-তে কোনো পেয়ার লাগবে না — সরাসরি 'Force' চাপুন।",
                        style = MaterialTheme.typography.labelSmall,
                        color = NeonCyanAccent
                    )
                    Spacer(Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        discoveredDevices.forEach { dev ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = peerCategoryIcon(dev.category),
                                            contentDescription = dev.kindLabel,
                                            tint = NeonCyanAccent,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                text = dev.name,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${dev.kindLabel} • ${dev.address}${if (dev.isBonded) " • Paired" else ""}",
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
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                peer.forceConnectDevice(
                                                    address = dev.address,
                                                    category = dev.category,
                                                    isAudioDevice = dev.isAudioDevice
                                                )
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = VibrantViolet),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                            modifier = Modifier.height(48.dp)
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
                                                onClick = {
                                                    peer.pairAndConnect(
                                                        address = dev.address,
                                                        asAudioProfile = dev.isAudioDevice
                                                    )
                                                },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                                modifier = Modifier.height(48.dp)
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
        }

        // 3. Paired Bluetooth Devices (Audio Speakers / Headsets & 2nd Android Phones)
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Paired Bluetooth Devices", style = MaterialTheme.typography.titleMedium)
                IconButton(
                    onClick = { peer.refreshPairedDevices() },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("peer_refresh_devices_btn")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh paired Bluetooth devices")
                }
            }
            if (pairedDevices.isEmpty()) {
                Text(
                    text = "No paired devices yet. Tap 'Scan Nearby Devices' above to pair a phone, speaker, or headset directly inside MYRA.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    pairedDevices.forEach { dev ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val isAudioConnected = dev.address in connectedAudioAddresses
                                val isAudioConnecting = connectingAudioAddress == dev.address
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = peerCategoryIcon(dev.category),
                                        contentDescription = dev.kindLabel,
                                        tint = if (isAudioConnected) EmeraldReady else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = dev.name,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = buildString {
                                                append(dev.kindLabel)
                                                append(" • ")
                                                append(dev.address)
                                                if (isAudioConnected) append(" • Audio Connected")
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isAudioConnected) EmeraldReady else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            if (isAudioConnected) {
                                                peer.disconnectAudioDevice(dev.address)
                                            } else {
                                                peer.connectAudioOrClassicDevice(dev.address)
                                            }
                                        },
                                        enabled = !isAudioConnecting,
                                        contentPadding = PaddingValues(horizontal = 12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                    ) {
                                        if (isAudioConnecting) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(14.dp),
                                                strokeWidth = 2.dp
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text("Linking", maxLines = 1, softWrap = false)
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.Headphones,
                                                contentDescription = "Audio",
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                if (isAudioConnected) "Disconnect" else "Audio",
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Button(
                                        onClick = { peer.connectToPeer(dev.address) },
                                        contentPadding = PaddingValues(horizontal = 12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Smartphone,
                                            contentDescription = "Link MYRA Phone",
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            "Link MYRA",
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Connected Device Screen Preview (every 3.5s over Wi-Fi or Bluetooth)
        val useWifiScreen = wifiRemote != null && wifiLinkState == WifiLinkState.CONNECTED_CONTROLLER
        val useBtScreen = !useWifiScreen && linkState == PeerLinkState.CONNECTED_CONTROLLER
        val activeScreenTransport = if (useWifiScreen) "Wi-Fi" else "Bluetooth"
        LiveRemoteScreenMirrorCard(
            isLinkedController = useWifiScreen || useBtScreen,
            deviceName = if (useWifiScreen) wifiConnectedDevice?.name else connectedPeerName,
            transportLabel = activeScreenTransport,
            screenBitmap = if (useWifiScreen) wifiScreenBitmap else btScreenBitmap,
            updatedAtMs = if (useWifiScreen) wifiScreenUpdatedAtMs else btScreenUpdatedAtMs,
            isMirrorActive = if (useWifiScreen) wifiScreenMirrorActive else btScreenMirrorActive,
            onToggleMirror = { enable ->
                if (useWifiScreen) {
                    wifiRemote?.setScreenMirrorEnabled(enable, 3500L)
                } else {
                    peer.setScreenMirrorEnabled(enable, 3500L)
                }
            },
            onCaptureOnce = {
                if (useWifiScreen) {
                    wifiRemote?.requestRemoteScreenshotOnce(silent = false)
                } else {
                    peer.requestRemoteScreenshotOnce(silent = false)
                }
            },
            onTapNormalized = { rx, ry ->
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                if (useWifiScreen) {
                    wifiRemote?.sendRemoteTapRatio(rx, ry)
                } else {
                    peer.sendRemoteTapRatio(rx, ry)
                }
            }
        )

        // 4. Remote Phone Hardware & App Controls (Flashlight, YouTube, Call, Apps via Wi-Fi or Bluetooth)
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text("Remote Phone Control", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                if (useWifiRemote) {
                    "Controlling ${wifiConnectedDevice?.name ?: "Wi-Fi Device"} over Same-Wi-Fi."
                } else {
                    "Control the connected second Android phone in real time over Wi-Fi or Bluetooth."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))

            // Flashlight On / Off
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        if (useWifiRemote) wifiRemote?.sendFlashlight(true) else peer.sendFlashlight(true)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("peer_flashlight_on_btn")
                ) {
                    Icon(Icons.Rounded.FlashlightOn, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Flashlight On")
                }
                OutlinedButton(
                    onClick = {
                        if (useWifiRemote) wifiRemote?.sendFlashlight(false) else peer.sendFlashlight(false)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("peer_flashlight_off_btn")
                ) {
                    Icon(Icons.Rounded.FlashlightOff, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Flashlight Off")
                }
            }

            Spacer(Modifier.height(10.dp))

            // Remote Media & Volume Controls on 2nd Phone
            Text(
                text = "Remote Media & Volume",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        if (useWifiRemote) wifiRemote?.sendRemoteMediaAction("prev") else peer.sendRemoteMediaAction("prev")
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous Track")
                }
                Button(
                    onClick = {
                        if (useWifiRemote) wifiRemote?.sendRemoteMediaAction("play_pause") else peer.sendRemoteMediaAction("play_pause")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = VibrantViolet),
                    modifier = Modifier
                        .weight(1.4f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play or Pause", tint = Color.White)
                    Spacer(Modifier.width(4.dp))
                    Text("Play/Pause", color = Color.White)
                }
                FilledTonalButton(
                    onClick = {
                        if (useWifiRemote) wifiRemote?.sendRemoteMediaAction("next") else peer.sendRemoteMediaAction("next")
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next Track")
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        if (useWifiRemote) wifiRemote?.sendRemoteMediaAction("vol_down") else peer.sendRemoteMediaAction("vol_down")
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.VolumeDown, contentDescription = "Volume Down")
                    Spacer(Modifier.width(4.dp))
                    Text("Vol -")
                }
                OutlinedButton(
                    onClick = {
                        if (useWifiRemote) wifiRemote?.sendRemoteMediaAction("mute") else peer.sendRemoteMediaAction("mute")
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.VolumeOff, contentDescription = "Mute")
                    Spacer(Modifier.width(4.dp))
                    Text("Mute")
                }
                OutlinedButton(
                    onClick = {
                        if (useWifiRemote) wifiRemote?.sendRemoteMediaAction("vol_up") else peer.sendRemoteMediaAction("vol_up")
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Volume Up")
                    Spacer(Modifier.width(4.dp))
                    Text("Vol +")
                }
            }

            Spacer(Modifier.height(10.dp))

            // Remote YouTube Song/Video
            OutlinedTextField(
                value = youtubeQuery,
                onValueChange = { youtubeQuery = it },
                label = { Text("YouTube song or video on 2nd phone") },
                placeholder = { Text("e.g. Arijit Singh / Coke Studio Bangla") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("peer_youtube_input")
            )
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = {
                    if (useWifiRemote) wifiRemote?.sendPlayYouTube(youtubeQuery) else peer.sendPlayYouTube(youtubeQuery)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("peer_youtube_play_btn")
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Play on Connected YouTube")
            }

            Spacer(Modifier.height(10.dp))

            // Remote Phone Call
            OutlinedTextField(
                value = callTarget,
                onValueChange = { callTarget = it },
                label = { Text("Call contact name or phone number from 2nd phone") },
                placeholder = { Text("e.g. 017XXXXXXXX or Mom") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("peer_call_input")
            )
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = {
                    if (useWifiRemote) wifiRemote?.sendPlaceCall(callTarget) else peer.sendPlaceCall(callTarget)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("peer_call_btn")
            ) {
                Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Call from Connected Phone")
            }

            Spacer(Modifier.height(10.dp))

            // Quick App Launch + Remote Speak
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = { if (useWifiRemote) wifiRemote?.sendOpenApp("WhatsApp") else peer.sendOpenApp("WhatsApp") },
                    label = { Text("WhatsApp") }
                )
                AssistChip(
                    onClick = { if (useWifiRemote) wifiRemote?.sendOpenApp("YouTube") else peer.sendOpenApp("YouTube") },
                    label = { Text("YouTube") }
                )
                AssistChip(
                    onClick = { if (useWifiRemote) wifiRemote?.sendOpenApp("Facebook") else peer.sendOpenApp("Facebook") },
                    label = { Text("Facebook") }
                )
                AssistChip(
                    onClick = { if (useWifiRemote) wifiRemote?.sendOpenApp("Camera") else peer.sendOpenApp("Camera") },
                    label = { Text("Camera") }
                )
            }

            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = remoteAppQuery,
                    onValueChange = { remoteAppQuery = it },
                    label = { Text("Open app on connected phone") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        if (remoteAppQuery.isNotBlank()) {
                            if (useWifiRemote) wifiRemote?.sendOpenApp(remoteAppQuery) else peer.sendOpenApp(remoteAppQuery)
                        }
                    },
                    modifier = Modifier.height(52.dp)
                ) {
                    Text("Open")
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = remoteSpeakText,
                    onValueChange = { remoteSpeakText = it },
                    label = { Text("Speak out loud on connected phone") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        if (remoteSpeakText.isNotBlank()) {
                            if (useWifiRemote) wifiRemote?.sendSpeakText(remoteSpeakText) else peer.sendSpeakText(remoteSpeakText)
                            remoteSpeakText = ""
                        }
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Rounded.Send, contentDescription = "Speak on remote phone")
                }
            }
        }

        // 4. Profile & Vault Transfer over Bluetooth
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text("Transfer Profile & Memory Vault", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "Instantly send your Personal JSON Profile (name, birthday, daily routines, food, medicine, likes/dislikes) directly to the connected Android phone over Bluetooth.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Also transfer API keys & voice settings",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = includeKeysInSync,
                    onCheckedChange = { includeKeysInSync = it }
                )
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { viewModel.transferProfileToPeer(includeKeysInSync) },
                colors = ButtonDefaults.buttonColors(containerColor = VibrantViolet),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("peer_transfer_profile_btn")
            ) {
                Icon(Icons.Rounded.Sync, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Transfer Profile to Connected Phone", color = Color.White)
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

private fun peerCategoryIcon(category: String): ImageVector {
    return when (category) {
        "tv" -> Icons.Rounded.Tv
        "computer" -> Icons.Rounded.Computer
        "phone" -> Icons.Rounded.Smartphone
        "audio" -> Icons.Rounded.Headphones
        "wearable" -> Icons.Rounded.Watch
        else -> Icons.Rounded.Bluetooth
    }
}
