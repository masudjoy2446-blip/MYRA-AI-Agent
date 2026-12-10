package com.example.ui.screens

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.UiState
import com.example.service.MyraAccessibilityService
import com.example.ui.components.GlassCard
import com.example.ui.components.MetricBadge
import com.example.viewmodel.ControlAutomationViewModel
import java.util.Locale

@Composable
fun ControlHubScreen(
    viewModel: ControlAutomationViewModel,
    initialSubTab: Int = 0
) {
    var selectedSubTab by rememberSaveable { mutableIntStateOf(initialSubTab.coerceIn(0, 6)) }
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    LaunchedEffect(initialSubTab) {
        if (initialSubTab in 0..6) {
            selectedSubTab = initialSubTab
        }
    }

    LaunchedEffect(selectedSubTab) {
        viewModel.clearStatusMessage()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Control & Automation Hub",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("System", "IR Remote", "BT Remote", "Phone Link", "Automate", "Files", "Comms").forEachIndexed { index, label ->
                FilterChip(
                    selected = selectedSubTab == index,
                    onClick = { selectedSubTab = index },
                    label = { Text(label) },
                    modifier = Modifier.testTag("control_tab_${label.lowercase().replace(" ", "_")}")
                )
            }
        }

        if (!statusMessage.isNullOrBlank() && selectedSubTab !in setOf(1, 2, 3)) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                onClick = { viewModel.clearStatusMessage() }
            ) {
                Text(
                    text = statusMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        LiveMacroStatusBanner(
            viewModel = viewModel,
            currentSubTab = selectedSubTab,
            onGoToBtRemote = {
                viewModel.requestBtRemoteMode(1)
                selectedSubTab = 2
            },
            onGoToAutomate = { selectedSubTab = 4 }
        )

        when (selectedSubTab) {
            0 -> SystemControlTab(viewModel)
            1 -> IrRemoteTab(
                viewModel = viewModel,
                onOpenPhoneLink = { selectedSubTab = 3 },
                onOpenBtRemote = { selectedSubTab = 2 }
            )
            2 -> PcControlTab(viewModel)
            3 -> PhoneLinkTab(viewModel)
            4 -> AutomationWorkflowsTab(
                viewModel = viewModel,
                onOpenBtRemote = {
                    viewModel.requestBtRemoteMode(1)
                    selectedSubTab = 2
                }
            )
            5 -> FileManagerTab(viewModel)
            else -> CommunicationTab(viewModel)
        }
    }
}

@Composable
private fun SystemControlTab(viewModel: ControlAutomationViewModel) {
    val context = LocalContext.current
    val activity = context as? Activity
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val clipboardText by viewModel.clipboardText.collectAsStateWithLifecycle()
    val fileAnalysis by viewModel.fileAnalysis.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Real Telemetry Grid
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MetricBadge(
                title = "RAM USAGE",
                value = "${telemetry.ramUsedMb} MB",
                subtitle = "of ${telemetry.ramTotalMb} MB",
                modifier = Modifier.weight(1f)
            )
            MetricBadge(
                title = "BATTERY",
                value = "${telemetry.batteryPercent}%",
                subtitle = if (telemetry.isCharging) "Charging • ${telemetry.batteryTempC}°C" else "${telemetry.batteryTempC}°C",
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MetricBadge(
                title = "STORAGE FREE",
                value = String.format(Locale.US, "%.1f GB", telemetry.storageFreeGb),
                subtitle = String.format(Locale.US, "of %.1f GB", telemetry.storageTotalGb),
                modifier = Modifier.weight(1f)
            )
            MetricBadge(
                title = "NETWORK / CPU",
                value = "${telemetry.cpuCores} Cores",
                subtitle = telemetry.networkLabel,
                modifier = Modifier.weight(1f)
            )
        }

        // Volume & Brightness Controls
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text("Audio & Display Controls", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(10.dp))

            Text(
                "Media Volume (${telemetry.mediaVolume}/${telemetry.mediaMaxVolume})",
                style = MaterialTheme.typography.labelMedium
            )
            Slider(
                value = telemetry.mediaVolume.toFloat(),
                onValueChange = { viewModel.setMediaVolume(it.toInt()) },
                valueRange = 0f..telemetry.mediaMaxVolume.toFloat(),
                modifier = Modifier.testTag("media_volume_slider")
            )

            Text(
                "Ring Volume (${telemetry.ringVolume}/${telemetry.ringMaxVolume})",
                style = MaterialTheme.typography.labelMedium
            )
            Slider(
                value = telemetry.ringVolume.toFloat(),
                onValueChange = { viewModel.setRingVolume(it.toInt()) },
                valueRange = 0f..telemetry.ringMaxVolume.toFloat()
            )

            Text(
                "Alarm Volume (${telemetry.alarmVolume}/${telemetry.alarmMaxVolume})",
                style = MaterialTheme.typography.labelMedium
            )
            Slider(
                value = telemetry.alarmVolume.toFloat(),
                onValueChange = { viewModel.setAlarmVolume(it.toInt()) },
                valueRange = 0f..telemetry.alarmMaxVolume.toFloat()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Display Brightness (${(telemetry.appBrightness * 100).toInt()}%)",
                    style = MaterialTheme.typography.labelMedium
                )
                if (!Settings.System.canWrite(context)) {
                    AssistChip(
                        onClick = {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                                Uri.parse("package:${context.packageName}")
                            )
                            context.startActivity(intent)
                        },
                        label = { Text("System Write") }
                    )
                }
            }
            Slider(
                value = telemetry.appBrightness,
                onValueChange = { viewModel.setBrightness(activity, it) },
                valueRange = 0.05f..1.0f,
                modifier = Modifier.testTag("brightness_slider")
            )
        }

        // Clipboard Manager
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Clipboard Manager", style = MaterialTheme.typography.titleMedium)
                Row {
                    IconButton(onClick = { viewModel.refreshClipboard() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh clipboard")
                    }
                    IconButton(onClick = { viewModel.clearClipboard() }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Clear clipboard")
                    }
                }
            }
            Text(
                text = clipboardText.ifBlank { "Clipboard is currently empty." },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { viewModel.summarizeClipboardWithAi() },
                    enabled = clipboardText.isNotBlank()
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("AI Analyze Clip")
                }
                OutlinedButton(
                    onClick = { viewModel.copyToClipboard("MYRA", "MYRA Neural Assistant Ready") }
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Test Copy")
                }
            }
        }

        if (fileAnalysis is UiState.Success) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                accentColor = MaterialTheme.colorScheme.secondary
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("AI Analysis", style = MaterialTheme.typography.titleMedium)
                    AssistChip(onClick = { viewModel.dismissFileAnalysis() }, label = { Text("Close") })
                }
                Spacer(Modifier.height(6.dp))
                Text((fileAnalysis as UiState.Success<String>).data, style = MaterialTheme.typography.bodySmall)
            }
        }

        // Window, Keyboard & Pointer Gesture Automation
        var keyboardAutoInput by remember { mutableStateOf("") }
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text("Window, Keyboard & Pointer Automation", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                "Requires MYRA Accessibility Service for window navigation, touch pointer gestures & text injection.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = { viewModel.runWindowGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME, "Home") },
                    label = { Text("Home") }
                )
                AssistChip(
                    onClick = { viewModel.runWindowGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK, "Back") },
                    label = { Text("Back") }
                )
                AssistChip(
                    onClick = { viewModel.runWindowGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS, "Recents") },
                    label = { Text("Recents") }
                )
                AssistChip(
                    onClick = { viewModel.runWindowGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, "Notifications") },
                    label = { Text("Notifications") }
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    AssistChip(
                        onClick = { viewModel.runWindowGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT, "Screenshot") },
                        label = { Text("Screenshot") }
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
                AssistChip(
                    onClick = { viewModel.swipeScreen("up") },
                    label = { Text("Swipe Up") }
                )
                AssistChip(
                    onClick = { viewModel.swipeScreen("down") },
                    label = { Text("Swipe Down") }
                )
                AssistChip(
                    onClick = { viewModel.swipeScreen("left") },
                    label = { Text("Swipe Left") }
                )
                AssistChip(
                    onClick = { viewModel.swipeScreen("right") },
                    label = { Text("Swipe Right") }
                )
                AssistChip(
                    onClick = { viewModel.tapScreenCenter() },
                    label = { Text("Center Tap") }
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = keyboardAutoInput,
                onValueChange = { keyboardAutoInput = it },
                label = { Text("Keyboard Automation Text") },
                placeholder = { Text("Text to inject into active focused input") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("keyboard_automation_input")
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { viewModel.injectKeyboardText(keyboardAutoInput) },
                    enabled = keyboardAutoInput.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Keyboard, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Inject Text")
                }
                OutlinedButton(
                    onClick = { MyraAccessibilityService.showKeyboardPicker(context) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Keyboard Picker")
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
