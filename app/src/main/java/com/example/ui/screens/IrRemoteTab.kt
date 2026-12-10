package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Input
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.service.IrApplianceCategory
import com.example.service.IrRemoteEngine
import com.example.service.PeerLinkState
import com.example.service.SmartTvBrandType
import com.example.service.WifiLinkState
import com.example.ui.components.GlassCard
import com.example.ui.components.ReadyBadge
import com.example.ui.theme.EmeraldReady
import com.example.ui.theme.NeonCyanAccent
import com.example.ui.theme.VibrantViolet
import com.example.viewmodel.ControlAutomationViewModel

@Composable
fun IrRemoteTab(
    viewModel: ControlAutomationViewModel,
    onOpenPhoneLink: () -> Unit = {},
    onOpenBtRemote: () -> Unit = {}
) {
    val haptic = LocalHapticFeedback.current
    val irEngine = viewModel.irEngine
    val peer = viewModel.bluetoothPeer
    val wifi = viewModel.wifiRemote
    val hidState by viewModel.hidState.collectAsStateWithLifecycle()
    val irLastResult by viewModel.irLastResult.collectAsStateWithLifecycle()
    val savedCustomButtons by viewModel.savedCustomIrButtons.collectAsStateWithLifecycle()
    val irScanState by viewModel.irScanState.collectAsStateWithLifecycle()

    val peerLinkState = peer?.linkState?.collectAsStateWithLifecycle()?.value ?: PeerLinkState.DISCONNECTED
    val isBtPeerConnected = peerLinkState == PeerLinkState.CONNECTED_CONTROLLER ||
        peerLinkState == PeerLinkState.CONNECTED_RECEIVER
    val wifiLinkState = wifi?.linkState?.collectAsStateWithLifecycle()?.value ?: WifiLinkState.DISCONNECTED
    val isWifiPeerConnected = wifiLinkState == WifiLinkState.CONNECTED_CONTROLLER ||
        wifiLinkState == WifiLinkState.CONNECTED_RECEIVER
    val isWifiSmartTvConnected = wifiLinkState == WifiLinkState.CONNECTED_SMART_TV
    val connectedSmartTv = wifi?.connectedSmartTv?.collectAsStateWithLifecycle()?.value
    val discoveredWifiDevices = wifi?.discoveredDevices?.collectAsStateWithLifecycle()?.value.orEmpty()
    val isWifiScanning = wifi?.isScanning?.collectAsStateWithLifecycle()?.value == true
    val wifiStatusNote = wifi?.statusNote?.collectAsStateWithLifecycle()?.value
    val isHidConnected = hidState.isReadyToSend

    val hasLocalIr = remember(irEngine) { irEngine?.hasIrEmitter() == true }
    val hardwareSummary = remember(irEngine) {
        irEngine?.supportedFrequencySummary() ?: "IR service unavailable"
    }
    val hasAnyRelay = hasLocalIr || isWifiPeerConnected || isWifiSmartTvConnected || isBtPeerConnected || isHidConnected

    var selectedCategory by remember { mutableStateOf(IrApplianceCategory.TV) }
    val brandsForCategory = remember(selectedCategory) {
        IrRemoteEngine.BRAND_PROFILES.filter { it.category == selectedCategory }
    }
    val preferredProfile = remember(selectedCategory, irScanState.lastMatchedBrandId, irScanState.lastMatchedCodeSet) {
        viewModel.getPreferredIrProfile(selectedCategory)
    }
    var selectedBrandId by remember(selectedCategory) {
        mutableStateOf(preferredProfile?.first ?: brandsForCategory.firstOrNull()?.id ?: "universal_tv")
    }
    var selectedCodeSet by remember(selectedCategory) {
        mutableIntStateOf(preferredProfile?.second ?: 1)
    }
    var showAutoWizard by remember { mutableStateOf(false) }
    var isAutoDeviceCurrentlyOn by remember { mutableStateOf(false) }
    var smartTvIpInput by remember { mutableStateOf("") }
    var smartTvBrandInput by remember { mutableStateOf(SmartTvBrandType.SAMSUNG_TIZEN) }
    var showSmartTvPanel by remember { mutableStateOf(false) }

    // Expanded AC state
    var acPowerOn by remember { mutableStateOf(true) }
    var acTempC by remember { mutableIntStateOf(24) }
    var acMode by remember { mutableStateOf("Cool") }
    var acFanSpeed by remember { mutableStateOf("Auto") }
    var acSwing by remember { mutableStateOf(false) }
    var acTurbo by remember { mutableStateOf(false) }
    var acSleep by remember { mutableStateOf(false) }
    var acEco by remember { mutableStateOf(false) }
    var acLightDisplay by remember { mutableStateOf(true) }
    var acTimerHours by remember { mutableIntStateOf(0) }

    fun triggerButton(action: String) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        viewModel.sendIrButton(selectedCategory, selectedBrandId, action, codeSet = selectedCodeSet)
    }

    fun triggerAcSync() {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        viewModel.sendAcIrState(
            brandId = selectedBrandId,
            powerOn = acPowerOn,
            tempC = acTempC,
            mode = acMode,
            fanSpeed = acFanSpeed,
            swing = acSwing,
            codeSet = selectedCodeSet,
            turbo = acTurbo,
            sleep = acSleep,
            eco = acEco,
            lightDisplay = acLightDisplay,
            timerHours = acTimerHours
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Hardware Status & Relay Card
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            accentColor = if (hasAnyRelay) EmeraldReady else VibrantViolet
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
                    Icon(
                        imageVector = Icons.Rounded.SettingsRemote,
                        contentDescription = "IR Remote Sensor",
                        tint = if (hasAnyRelay) EmeraldReady else VibrantViolet
                    )
                    Column {
                        Text(
                            text = "Universal IR Remote",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = hardwareSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                ReadyBadge(
                    text = when {
                        isWifiSmartTvConnected -> "Wi-Fi TV"
                        hasLocalIr -> "IR Ready"
                        isWifiPeerConnected -> "Wi-Fi Relay"
                        isBtPeerConnected -> "BT Relay"
                        isHidConnected -> "BT HID"
                        else -> "No IR LED"
                    },
                    ready = hasAnyRelay
                )
            }

            if (!hasLocalIr) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = when {
                        isWifiSmartTvConnected ->
                            "Connected to ${connectedSmartTv?.name ?: "Smart TV"} over Wi-Fi — TV buttons control your Smart TV directly without an IR LED!"
                        isWifiPeerConnected ->
                            "No IR LED on this phone — signals automatically relay over Wi-Fi to your connected 2nd phone."
                        isBtPeerConnected ->
                            "No IR LED on this phone — signals automatically relay over Bluetooth to your connected 2nd phone."
                        isHidConnected ->
                            "No IR LED on this phone — TV/Media navigation keys forward via Bluetooth HID; connect an IR phone in Phone Link for AC/Fan/RGB."
                        else ->
                            "This phone has no built-in physical IR Blaster LED. Connect a Samsung/LG Smart TV over Wi-Fi below, link an IR 2nd phone via Phone Link, or use BT Remote."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!isWifiPeerConnected && !isBtPeerConnected && !isWifiSmartTvConnected) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onOpenPhoneLink,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("ir_jump_phone_link_btn")
                        ) {
                            Text("Open Phone Link")
                        }
                        OutlinedButton(
                            onClick = onOpenBtRemote,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("ir_jump_bt_remote_btn")
                        ) {
                            Text("Open BT Remote")
                        }
                    }
                }
            }
        }

        // Inline Live Signal Feedback Banner
        val feedback = irLastResult
        if (feedback != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ir_feedback_banner"),
                shape = RoundedCornerShape(14.dp),
                color = if (feedback.success) EmeraldReady.copy(alpha = 0.14f) else Color(0xFFD9383A).copy(alpha = 0.14f),
                border = BorderStroke(
                    1.dp,
                    if (feedback.success) EmeraldReady.copy(alpha = 0.45f) else Color(0xFFD9383A).copy(alpha = 0.45f)
                ),
                onClick = { viewModel.clearIrLastResult() }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (feedback.success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = if (feedback.success) EmeraldReady else Color(0xFFFF6E6E)
                    )
                    Text(
                        text = feedback.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (feedback.success) EmeraldReady else Color(0xFFFF8A8A),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 2. Appliance Category Selector + Prominent Auto Match Trigger
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = { showAutoWizard = !showAutoWizard },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (showAutoWizard || irScanState.isScanning) EmeraldReady else VibrantViolet
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("ir_auto_wizard_toggle_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = "Auto Detect IR",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (irScanState.isScanning) "অটো চলছে..." else "অটো (Auto)",
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }

            IrApplianceCategory.entries.forEach { cat ->
                val icon = when (cat) {
                    IrApplianceCategory.TV -> Icons.Rounded.Tv
                    IrApplianceCategory.AC -> Icons.Rounded.AcUnit
                    IrApplianceCategory.FAN -> Icons.Rounded.Air
                    IrApplianceCategory.STB_AUDIO -> Icons.Rounded.Speaker
                    IrApplianceCategory.RGB_LIGHT -> Icons.Rounded.Lightbulb
                    IrApplianceCategory.PROJECTOR -> Icons.Rounded.Videocam
                    IrApplianceCategory.CAMERA -> Icons.Rounded.CameraAlt
                    IrApplianceCategory.CUSTOM -> Icons.Rounded.SettingsRemote
                }
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    leadingIcon = {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    label = { Text(cat.label) },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("ir_cat_${cat.name.lowercase()}")
                )
            }
        }

        // 2a. Interactive Smart Auto IR Matching Wizard (Device Picker -> ON/OFF State -> Power ON / VOL+ / Speed+ / Temp Scan)
        if (showAutoWizard || irScanState.isScanning) {
            val autoEligibleCategories = remember {
                IrApplianceCategory.entries.filter { it != IrApplianceCategory.CUSTOM }
            }
            val activeWizardCat = if (selectedCategory == IrApplianceCategory.CUSTOM) {
                IrApplianceCategory.TV
            } else {
                selectedCategory
            }
            val offHint = when (activeWizardCat) {
                IrApplianceCategory.CAMERA -> "সাথে সাথে শাটার ক্লিক (Shutter) সিগন্যাল পাঠাবে"
                IrApplianceCategory.RGB_LIGHT -> "লাইট চালু (ON) করার সিগন্যাল একের পর এক পাঠাবে"
                else -> "${activeWizardCat.bengaliLabel} চালু (Power ON) করার সিগন্যাল একের পর এক পাঠাবে"
            }
            val onHint = when (activeWizardCat) {
                IrApplianceCategory.TV,
                IrApplianceCategory.STB_AUDIO,
                IrApplianceCategory.PROJECTOR -> "ভলিউম আপ (VOL+) সিগন্যাল একের পর এক পাঠাবে"
                IrApplianceCategory.AC -> "তাপমাত্রা পরিবর্তন (25°C) সিগন্যাল একের পর এক পাঠাবে"
                IrApplianceCategory.FAN -> "ফ্যান স্পিড বাড়ানোর (Speed+) সিগন্যাল একের পর এক পাঠাবে"
                IrApplianceCategory.RGB_LIGHT -> "আলো বাড়ানোর (Bright+) সিগন্যাল একের পর এক পাঠাবে"
                IrApplianceCategory.CAMERA -> "২-সেকেন্ড টাইমার শাটার সিগন্যাল একের পর এক পাঠাবে"
                IrApplianceCategory.CUSTOM -> "কাস্টম সিগন্যাল পাঠাবে"
            }

            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ir_auto_wizard_card"),
                accentColor = if (irScanState.isScanning) EmeraldReady else NeonCyanAccent
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "অটো আইআর সিগন্যাল ম্যাচিং (Auto)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "ডিভাইস ও অন/অফ অবস্থা বেছে নিলে রিমোট নিজে থেকেই সঠিক সিগন্যাল খুঁজবে",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!irScanState.isScanning) {
                        OutlinedButton(
                            onClick = { showAutoWizard = false },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Close")
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    text = "১. কোন ডিভাইস চালাতে চান? (নাম বেছে নিন)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = NeonCyanAccent
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    autoEligibleCategories.forEach { cat ->
                        FilterChip(
                            selected = activeWizardCat == cat,
                            onClick = {
                                if (!irScanState.isScanning) {
                                    selectedCategory = cat
                                }
                            },
                            label = { Text("${cat.bengaliLabel} (${cat.label})") },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("ir_auto_dev_${cat.name.lowercase()}")
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    text = if (activeWizardCat == IrApplianceCategory.CAMERA) {
                        "২. কোন মোড টেস্ট করবেন?"
                    } else {
                        "২. আপনার ${activeWizardCat.bengaliLabel} এখন কি অবস্থায় আছে?"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = NeonCyanAccent
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = {
                            if (!irScanState.isScanning) isAutoDeviceCurrentlyOn = false
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = if (!isAutoDeviceCurrentlyOn) {
                            VibrantViolet.copy(alpha = 0.24f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        },
                        border = BorderStroke(
                            1.5.dp,
                            if (!isAutoDeviceCurrentlyOn) VibrantViolet else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 64.dp)
                            .testTag("ir_auto_state_off_btn")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PowerSettingsNew,
                                    contentDescription = "Device OFF",
                                    tint = if (!isAutoDeviceCurrentlyOn) Color(0xFFFF7A7A) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (activeWizardCat == IrApplianceCategory.CAMERA) "Instant" else "বন্ধ আছে (OFF)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = offHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        onClick = {
                            if (!irScanState.isScanning) isAutoDeviceCurrentlyOn = true
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isAutoDeviceCurrentlyOn) {
                            EmeraldReady.copy(alpha = 0.2f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        },
                        border = BorderStroke(
                            1.5.dp,
                            if (isAutoDeviceCurrentlyOn) EmeraldReady else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 64.dp)
                            .testTag("ir_auto_state_on_btn")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VolumeUp,
                                    contentDescription = "Device ON",
                                    tint = if (isAutoDeviceCurrentlyOn) EmeraldReady else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (activeWizardCat == IrApplianceCategory.CAMERA) "2s Delay" else "চালু আছে (ON)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = onHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                if (!irScanState.isScanning) {
                    Button(
                        onClick = {
                            selectedCategory = activeWizardCat
                            viewModel.startIrAutoScan(
                                category = activeWizardCat,
                                isDeviceCurrentlyOn = isAutoDeviceCurrentlyOn
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = VibrantViolet),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("ir_auto_wizard_start_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Start Auto Scan",
                            tint = Color.White
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (isAutoDeviceCurrentlyOn) {
                                "অটো শুরু করুন (${activeWizardCat.bengaliLabel} চালু আছে)"
                            } else {
                                "অটো শুরু করুন (${activeWizardCat.bengaliLabel} বন্ধ আছে)"
                            },
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = VibrantViolet.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, EmeraldReady.copy(alpha = 0.55f))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val progress = if (irScanState.totalSteps > 0) {
                                irScanState.stepIndex.toFloat() / irScanState.totalSteps.toFloat()
                            } else 0f
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                            )
                            Text(
                                text = "${irScanState.category.bengaliLabel} (${if (irScanState.isDeviceCurrentlyOn) "চালু আছে" else "বন্ধ আছে"}) • ধাপ ${irScanState.stepIndex}/${irScanState.totalSteps}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldReady
                            )
                            Text(
                                text = irScanState.statusText,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "ফোনটি ${irScanState.category.bengaliLabel}-এর দিকে ধরে রাখুন। কাজ করলেই নিচের সবুজ বাটনে চাপ দিন!",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Button(
                                onClick = {
                                    if (irScanState.currentBrandId.isNotBlank()) {
                                        selectedCategory = irScanState.category
                                        selectedBrandId = irScanState.currentBrandId
                                        selectedCodeSet = irScanState.currentCodeSet
                                    }
                                    viewModel.stopIrAutoScan(matched = true)
                                    showAutoWizard = false
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldReady),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("ir_auto_scan_match_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Save matched code",
                                    tint = Color.White
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "কাজ করেছে! সেভ করুন (${irScanState.currentBrandName})",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { viewModel.stepIrAutoScan(-1) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("ir_auto_prev_btn")
                                ) {
                                    Text("আগেরটি")
                                }
                                FilledTonalButton(
                                    onClick = { viewModel.togglePauseIrAutoScan() },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("ir_auto_pause_btn")
                                ) {
                                    Text(if (irScanState.isPaused) "চালু" else "পজ")
                                }
                                OutlinedButton(
                                    onClick = { viewModel.stepIrAutoScan(1) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("ir_auto_next_btn")
                                ) {
                                    Text("পরেরটি")
                                }
                                OutlinedButton(
                                    onClick = { viewModel.stopIrAutoScan(matched = false) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("ir_auto_stop_btn")
                                ) {
                                    Text("বন্ধ")
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2b. Direct Wi-Fi Smart TV Card (Samsung Tizen / LG webOS — works without IR Blaster)
        if (selectedCategory == IrApplianceCategory.TV) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                accentColor = if (isWifiSmartTvConnected) EmeraldReady else NeonCyanAccent
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Wifi,
                            contentDescription = "Wi-Fi Smart TV",
                            tint = if (isWifiSmartTvConnected) EmeraldReady else NeonCyanAccent
                        )
                        Column {
                            Text(
                                text = "Wi-Fi Smart TV Control (No IR Needed)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = connectedSmartTv?.let { "${it.name} (${it.hostAddress}) • Connected" }
                                    ?: "Samsung Tizen & LG webOS over Wi-Fi",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { showSmartTvPanel = !showSmartTvPanel },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("wifi_smart_tv_toggle_btn")
                    ) {
                        Text(if (showSmartTvPanel) "Hide" else if (isWifiSmartTvConnected) "Manage" else "Connect")
                    }
                }

                if (showSmartTvPanel) {
                    Spacer(Modifier.height(10.dp))
                    if (isWifiSmartTvConnected && connectedSmartTv != null) {
                        Button(
                            onClick = { viewModel.disconnectSmartTv() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD9383A)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("wifi_smart_tv_disconnect_btn")
                        ) {
                            Text("Disconnect ${connectedSmartTv.name}", color = Color.White)
                        }
                    } else {
                        val tvCandidates = discoveredWifiDevices.filter {
                            it.category == "samsung_tv" || it.category == "lg_tv" || it.category == "cast_tv"
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = { wifi?.scanWifiDevices() },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("wifi_smart_tv_scan_btn")
                            ) {
                                Text(if (isWifiScanning) "Scanning Wi-Fi..." else "Auto-Scan Smart TVs")
                            }
                        }

                        if (!wifiStatusNote.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = wifiStatusNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = NeonCyanAccent
                            )
                        }

                        if (tvCandidates.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            tvCandidates.forEach { tvDev ->
                                OutlinedButton(
                                    onClick = { wifi?.connectToDevice(tvDev) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text("Connect ${tvDev.name} (${tvDev.protocolTag})")
                                }
                                Spacer(Modifier.height(4.dp))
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
                                SmartTvBrandType.SAMSUNG_TIZEN,
                                SmartTvBrandType.LG_WEBOS
                            ).forEach { tvBrand ->
                                FilterChip(
                                    selected = smartTvBrandInput == tvBrand,
                                    onClick = { smartTvBrandInput = tvBrand },
                                    label = { Text(tvBrand.label) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = smartTvIpInput,
                                onValueChange = { smartTvIpInput = it },
                                label = { Text("TV Wi-Fi IP (e.g. 192.168.1.45)") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("wifi_smart_tv_ip_input")
                            )
                            Button(
                                onClick = { viewModel.connectSmartTvManual(smartTvIpInput, smartTvBrandInput) },
                                colors = ButtonDefaults.buttonColors(containerColor = VibrantViolet),
                                modifier = Modifier
                                    .height(52.dp)
                                    .testTag("wifi_smart_tv_connect_btn")
                            ) {
                                Text("Link", color = Color.White)
                            }
                        }
                    }
                }
            }
        }

        // 3. Brand Profile + Signal Code Set Switcher + Quick Auto Trigger
        if (brandsForCategory.isNotEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Select ${selectedCategory.label} Brand",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (preferredProfile != null && preferredProfile.first == selectedBrandId) {
                            Text(
                                text = "✓ Saved Match • Code #${preferredProfile.second}",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldReady
                            )
                        }
                    }
                    FilledTonalButton(
                        onClick = {
                            if (irScanState.isScanning) {
                                viewModel.stopIrAutoScan(matched = false)
                            } else {
                                showAutoWizard = true
                            }
                        },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("ir_auto_scan_btn")
                    ) {
                        Text(if (irScanState.isScanning) "Stop Scan" else "অটো খুঁজুন")
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    brandsForCategory.forEach { profile ->
                        FilterChip(
                            selected = selectedBrandId == profile.id,
                            onClick = {
                                selectedBrandId = profile.id
                                viewModel.savePreferredIrProfile(selectedCategory, profile.id, selectedCodeSet)
                            },
                            label = { Text(profile.name) },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("ir_brand_${profile.id}")
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Signal Variant:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    (1..3).forEach { variant ->
                        FilterChip(
                            selected = selectedCodeSet == variant,
                            onClick = {
                                selectedCodeSet = variant
                                viewModel.savePreferredIrProfile(selectedCategory, selectedBrandId, variant)
                            },
                            label = { Text("Code #$variant") },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("ir_codeset_${variant}_chip")
                        )
                    }
                }
                Text(
                    text = "রিমোট কাজ না করলে ওপরের 'অটো (Auto)' বাটনে চাপ দিয়ে ডিভাইস ও অন/অফ অবস্থা বেছে নিন।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 4. Category-Specific Remote Surface
        when (selectedCategory) {
            IrApplianceCategory.TV -> TvRemotePanel(onCommand = ::triggerButton)
            IrApplianceCategory.AC -> AcRemotePanel(
                powerOn = acPowerOn,
                tempC = acTempC,
                mode = acMode,
                fanSpeed = acFanSpeed,
                swing = acSwing,
                turbo = acTurbo,
                sleep = acSleep,
                eco = acEco,
                lightDisplay = acLightDisplay,
                timerHours = acTimerHours,
                onPowerToggle = {
                    acPowerOn = !acPowerOn
                    triggerAcSync()
                },
                onTempChange = { nextTemp ->
                    acTempC = nextTemp.coerceIn(16, 30)
                    acPowerOn = true
                    triggerAcSync()
                },
                onModeChange = { nextMode ->
                    acMode = nextMode
                    acPowerOn = true
                    triggerAcSync()
                },
                onFanChange = { nextFan ->
                    acFanSpeed = nextFan
                    acPowerOn = true
                    triggerAcSync()
                },
                onSwingToggle = {
                    acSwing = !acSwing
                    acPowerOn = true
                    triggerAcSync()
                },
                onTurboToggle = {
                    acTurbo = !acTurbo
                    acPowerOn = true
                    triggerAcSync()
                },
                onSleepToggle = {
                    acSleep = !acSleep
                    acPowerOn = true
                    triggerAcSync()
                },
                onEcoToggle = {
                    acEco = !acEco
                    acPowerOn = true
                    triggerAcSync()
                },
                onLightDisplayToggle = {
                    acLightDisplay = !acLightDisplay
                    triggerAcSync()
                },
                onCycleTimer = {
                    acTimerHours = when (acTimerHours) {
                        0 -> 1
                        1 -> 2
                        2 -> 4
                        4 -> 8
                        else -> 0
                    }
                    triggerAcSync()
                }
            )
            IrApplianceCategory.FAN -> FanRemotePanel(onCommand = ::triggerButton)
            IrApplianceCategory.STB_AUDIO -> StbAudioRemotePanel(onCommand = ::triggerButton)
            IrApplianceCategory.RGB_LIGHT -> RgbLightRemotePanel(onCommand = ::triggerButton)
            IrApplianceCategory.PROJECTOR -> ProjectorRemotePanel(onCommand = ::triggerButton)
            IrApplianceCategory.CAMERA -> CameraRemotePanel(brandId = selectedBrandId, onCommand = ::triggerButton)
            IrApplianceCategory.CUSTOM -> CustomIrRemotePanel(
                savedButtons = savedCustomButtons,
                onSendCustomPattern = { mode, addr, cmd, rawPayload, freq ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.sendCustomIrPattern(mode, addr, cmd, rawPayload, freq)
                },
                onSaveCustomButton = { name, addr, cmd, freq, mode, rawPayload ->
                    viewModel.saveCustomIrButton(name, addr, cmd, freq, mode, rawPayload)
                },
                onDeleteCustomButton = { id ->
                    viewModel.deleteCustomIrButton(id)
                }
            )
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun TvRemotePanel(onCommand: (String) -> Unit) {
    var showDigits by remember { mutableStateOf(false) }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        // Top Row: Power, Source, Mute
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { onCommand("power") },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD9383A)),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("ir_tv_power_btn")
            ) {
                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = "TV Power", tint = Color.White)
                Spacer(Modifier.width(4.dp))
                Text("Power", color = Color.White)
            }
            FilledTonalButton(
                onClick = { onCommand("source") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("ir_tv_source_btn")
            ) {
                Icon(Icons.Rounded.Input, contentDescription = "TV Input Source", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Source")
            }
            OutlinedButton(
                onClick = { onCommand("mute") },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("ir_tv_mute_btn")
            ) {
                Icon(Icons.AutoMirrored.Rounded.VolumeOff, contentDescription = "TV Mute", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Mute")
            }
        }

        Spacer(Modifier.height(8.dp))
        // Quick TV Utility Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "info" to "Info",
                "guide" to "Guide",
                "sleep" to "Sleep",
                "aspect" to "Aspect",
                "prev_ch" to "Last Ch",
                "exit" to "Exit"
            ).forEach { (act, lbl) ->
                OutlinedButton(
                    onClick = { onCommand(act) },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("ir_tv_${act}_btn")
                ) {
                    Text(lbl)
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        // D-Pad Navigation
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IrRoundIconButton(Icons.Rounded.KeyboardArrowUp, "Up", "ir_tv_up_btn") { onCommand("up") }
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IrRoundIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Left", "ir_tv_left_btn") { onCommand("left") }
                Button(
                    onClick = { onCommand("ok") },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = VibrantViolet),
                    modifier = Modifier
                        .size(64.dp)
                        .testTag("ir_tv_ok_btn")
                ) {
                    Text("OK", fontWeight = FontWeight.Bold, color = Color.White)
                }
                IrRoundIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Right", "ir_tv_right_btn") { onCommand("right") }
            }
            IrRoundIconButton(Icons.Rounded.KeyboardArrowDown, "Down", "ir_tv_down_btn") { onCommand("down") }
        }

        Spacer(Modifier.height(14.dp))
        // Vol +/- , Home / Menu / Back , Ch +/-
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(6.dp)) {
                    FilledTonalButton(
                        onClick = { onCommand("vol_up") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("ir_tv_vol_up_btn")
                    ) { Icon(Icons.Rounded.Add, contentDescription = "Volume Up") }
                    Text("VOL", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 6.dp))
                    FilledTonalButton(
                        onClick = { onCommand("vol_down") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("ir_tv_vol_down_btn")
                    ) { Icon(Icons.Rounded.Remove, contentDescription = "Volume Down") }
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { onCommand("home") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("ir_tv_home_btn")
                ) {
                    Icon(Icons.Rounded.Home, contentDescription = "TV Home", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Home")
                }
                OutlinedButton(
                    onClick = { onCommand("menu") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("ir_tv_menu_btn")
                ) {
                    Icon(Icons.Rounded.Menu, contentDescription = "TV Menu", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Menu")
                }
                OutlinedButton(
                    onClick = { onCommand("back") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("ir_tv_back_btn")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "TV Back", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Back")
                }
            }

            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(6.dp)) {
                    FilledTonalButton(
                        onClick = { onCommand("ch_up") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("ir_tv_ch_up_btn")
                    ) { Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Channel Up") }
                    Text("CH", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 6.dp))
                    FilledTonalButton(
                        onClick = { onCommand("ch_down") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("ir_tv_ch_down_btn")
                    ) { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Channel Down") }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        // Media Playback Row
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { onCommand("rewind") }, modifier = Modifier.weight(1f).height(48.dp)) {
                Icon(Icons.Rounded.FastRewind, contentDescription = "Rewind")
            }
            FilledTonalButton(onClick = { onCommand("play") }, modifier = Modifier.weight(1f).height(48.dp)) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Play")
            }
            FilledTonalButton(onClick = { onCommand("pause") }, modifier = Modifier.weight(1f).height(48.dp)) {
                Icon(Icons.Rounded.Pause, contentDescription = "Pause")
            }
            OutlinedButton(onClick = { onCommand("stop") }, modifier = Modifier.weight(1f).height(48.dp)) {
                Icon(Icons.Rounded.Stop, contentDescription = "Stop")
            }
            OutlinedButton(onClick = { onCommand("fast_forward") }, modifier = Modifier.weight(1f).height(48.dp)) {
                Icon(Icons.Rounded.FastForward, contentDescription = "Fast Forward")
            }
        }

        Spacer(Modifier.height(8.dp))
        // Teletext / App Color Keys
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                "red" to Color(0xFFD9383A),
                "green" to Color(0xFF2E9E5B),
                "yellow" to Color(0xFFE0B422),
                "blue" to Color(0xFF2B6FD9)
            ).forEach { (act, tint) ->
                Button(
                    onClick = { onCommand(act) },
                    colors = ButtonDefaults.buttonColors(containerColor = tint),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("ir_tv_color_${act}_btn")
                ) {
                    Text(
                        text = act.first().uppercase(),
                        color = if (act == "yellow") Color.Black else Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { showDigits = !showDigits },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("ir_tv_toggle_digits_btn")
        ) {
            Text(if (showDigits) "Hide Number Pad (0–9)" else "Show Number Pad (0–9)")
        }

        if (showDigits) {
            Spacer(Modifier.height(10.dp))
            IrNumberPadGrid(prefixTag = "ir_tv", onDigit = onCommand)
        }
    }
}

@Composable
private fun AcRemotePanel(
    powerOn: Boolean,
    tempC: Int,
    mode: String,
    fanSpeed: String,
    swing: Boolean,
    turbo: Boolean,
    sleep: Boolean,
    eco: Boolean,
    lightDisplay: Boolean,
    timerHours: Int,
    onPowerToggle: () -> Unit,
    onTempChange: (Int) -> Unit,
    onModeChange: (String) -> Unit,
    onFanChange: (String) -> Unit,
    onSwingToggle: () -> Unit,
    onTurboToggle: () -> Unit,
    onSleepToggle: () -> Unit,
    onEcoToggle: () -> Unit,
    onLightDisplayToggle: () -> Unit,
    onCycleTimer: () -> Unit
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        // LCD Display
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, NeonCyanAccent.copy(alpha = 0.45f)),
            color = Color.Transparent
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.linearGradient(colors = listOf(Color(0xFF0E1D2F), Color(0xFF162B45))))
                    .padding(18.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (powerOn) "AC POWER ON" else "AC STANDBY OFF",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (powerOn) EmeraldReady else Color(0xFFFF7D7D)
                        )
                        Text(
                            text = if (timerHours > 0) "Timer ${timerHours}h • Swing ${if (swing) "ON" else "OFF"}"
                            else "Swing: ${if (swing) "ON" else "OFF"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = NeonCyanAccent
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "${tempC}°C",
                        fontSize = 46.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Text("Mode: $mode", style = MaterialTheme.typography.bodySmall, color = Color(0xFFB5D6FF))
                        Text("Fan: $fanSpeed", style = MaterialTheme.typography.bodySmall, color = Color(0xFFB5D6FF))
                        val flags = listOfNotNull(
                            if (turbo) "TURBO" else null,
                            if (sleep) "SLEEP" else null,
                            if (eco) "ECO" else null,
                            if (!lightDisplay) "LED OFF" else null
                        ).joinToString("•")
                        if (flags.isNotBlank()) {
                            Text(flags, style = MaterialTheme.typography.bodySmall, color = EmeraldReady)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        // Power + Temp Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onPowerToggle,
                colors = ButtonDefaults.buttonColors(containerColor = if (powerOn) Color(0xFFD9383A) else EmeraldReady),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("ir_ac_power_btn")
            ) {
                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = "AC Power", tint = Color.White)
                Spacer(Modifier.width(6.dp))
                Text(if (powerOn) "Turn OFF" else "Turn ON", color = Color.White)
            }
            FilledTonalButton(
                onClick = { onTempChange(tempC - 1) },
                modifier = Modifier
                    .height(50.dp)
                    .defaultMinSize(minWidth = 60.dp)
                    .testTag("ir_ac_temp_down_btn")
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = "Decrease Temperature")
                Text(" -")
            }
            FilledTonalButton(
                onClick = { onTempChange(tempC + 1) },
                modifier = Modifier
                    .height(50.dp)
                    .defaultMinSize(minWidth = 60.dp)
                    .testTag("ir_ac_temp_up_btn")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Increase Temperature")
                Text(" +")
            }
        }

        Spacer(Modifier.height(8.dp))
        // Quick Temperature Presets
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(18 to "18°C Chill", 24 to "24°C Comfort", 26 to "26°C Saver").forEach { (t, lbl) ->
                OutlinedButton(
                    onClick = { onTempChange(t) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("ir_ac_preset_${t}_btn")
                ) {
                    Text(lbl)
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Text("Mode", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Auto", "Cool", "Dry", "Fan", "Heat").forEach { option ->
                FilterChip(
                    selected = mode == option,
                    onClick = { onModeChange(option) },
                    label = { Text(option) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Text("Fan Speed", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Auto", "Low", "Med", "High").forEach { option ->
                FilterChip(
                    selected = fanSpeed == option,
                    onClick = { onFanChange(option) },
                    label = { Text(option) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Text("AC Features", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = swing,
                onClick = onSwingToggle,
                label = { Text("Swing") },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("ir_ac_swing_btn")
            )
            FilterChip(
                selected = turbo,
                onClick = onTurboToggle,
                label = { Text("Turbo / Jet") },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("ir_ac_turbo_btn")
            )
            FilterChip(
                selected = sleep,
                onClick = onSleepToggle,
                label = { Text("Sleep") },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("ir_ac_sleep_btn")
            )
            FilterChip(
                selected = eco,
                onClick = onEcoToggle,
                label = { Text("Eco") },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("ir_ac_eco_btn")
            )
            FilterChip(
                selected = lightDisplay,
                onClick = onLightDisplayToggle,
                label = { Text("LED") },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("ir_ac_led_btn")
            )
            FilterChip(
                selected = timerHours > 0,
                onClick = onCycleTimer,
                label = { Text(if (timerHours > 0) "Timer ${timerHours}h" else "Timer") },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("ir_ac_timer_btn")
            )
        }
    }
}
