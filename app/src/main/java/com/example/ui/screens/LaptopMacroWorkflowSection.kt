package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.service.PcMacroStep
import com.example.service.PcMacroStepType
import com.example.service.PcMacroWorkflow
import com.example.ui.components.GlassCard
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.EmeraldReady
import com.example.ui.theme.NeonCyanAccent
import com.example.ui.theme.ObsidianContainerHigh
import com.example.ui.theme.VibrantViolet
import com.example.viewmodel.ControlAutomationViewModel
import java.util.Locale
import kotlin.math.roundToLong

@Composable
fun LiveMacroStatusBanner(
    viewModel: ControlAutomationViewModel,
    currentSubTab: Int,
    onGoToBtRemote: () -> Unit,
    onGoToAutomate: () -> Unit
) {
    val macroState by viewModel.macroState.collectAsStateWithLifecycle()
    val hidState by viewModel.hidState.collectAsStateWithLifecycle()

    if (!macroState.isRecording && !macroState.isRepeating && !macroState.isRunningOnce) {
        return
    }

    val isRec = macroState.isRecording
    val accent = if (isRec) CrimsonAlert else NeonCyanAccent

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("live_macro_status_banner"),
        shape = RoundedCornerShape(16.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.2.dp, accent.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isRec) Icons.Rounded.FiberManualRecord else Icons.Rounded.Repeat,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = when {
                                isRec -> "REC Workflow • ${macroState.recordedSteps.size} actions"
                                macroState.isChainActive && macroState.isRepeating ->
                                    "Sequence (${macroState.activeChainIndex}/${macroState.totalChainItems}) • Loop #${macroState.currentLoopCount}"
                                macroState.isChainActive ->
                                    "Sequence (${macroState.activeChainIndex}/${macroState.totalChainItems}) • ${macroState.activeMacroName.orEmpty()}"
                                macroState.isRepeating ->
                                    "Repeating: ${macroState.activeMacroName.orEmpty()} (Loop #${macroState.currentLoopCount})"
                                else -> "Running: ${macroState.activeMacroName.orEmpty()}"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val sub = if (isRec) {
                            if (hidState.isReadyToSend) {
                                "Move mouse, click, copy/paste or type in BT Remote — wait ${formatMacroSeconds(macroState.defaultClickDelayMs)}"
                            } else {
                                "Connect Laptop in BT Remote first, then click/type"
                            }
                        } else {
                            macroState.statusText.ifBlank {
                                "Step ${macroState.currentStepIndex}/${macroState.totalSteps}"
                            }
                        }
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (!isRec && macroState.totalSteps > 0) {
                LinearProgressIndicator(
                    progress = {
                        (macroState.currentStepIndex.toFloat() / macroState.totalSteps.coerceAtLeast(1)).coerceIn(0f, 1f)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    color = NeonCyanAccent
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isRec) {
                    if (currentSubTab != 2) {
                        FilledTonalButton(
                            onClick = onGoToBtRemote,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("banner_open_bt_remote_btn")
                        ) {
                            Icon(Icons.Rounded.Mouse, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Touchpad & Keys")
                        }
                    } else {
                        OutlinedButton(
                            onClick = onGoToAutomate,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("banner_open_automate_btn")
                        ) {
                            Text("Automate Tab")
                        }
                    }
                    Button(
                        onClick = { viewModel.stopAndSaveMacroRecording() },
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("banner_stop_save_workflow_btn")
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Stop & Save")
                    }
                } else {
                    Button(
                        onClick = { viewModel.stopMacroRepeatLoop() },
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("banner_stop_repeat_workflow_btn")
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Stop Repeat Workflow")
                    }
                }
            }
        }
    }
}

@Composable
fun LaptopMacroWorkflowSection(
    viewModel: ControlAutomationViewModel,
    onOpenBtRemote: () -> Unit
) {
    val hidState by viewModel.hidState.collectAsStateWithLifecycle()
    val macroState by viewModel.macroState.collectAsStateWithLifecycle()
    val savedMacros by viewModel.savedMacros.collectAsStateWithLifecycle()
    val macroChain by viewModel.macroChain.collectAsStateWithLifecycle()

    var inlineTypeInput by remember { mutableStateOf("") }
    var customDelaySecInput by remember(macroState.defaultClickDelayMs) {
        mutableStateOf(formatNumericSeconds(macroState.defaultClickDelayMs))
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        accentColor = when {
            macroState.isRecording -> CrimsonAlert
            macroState.isRepeating -> NeonCyanAccent
            hidState.isReadyToSend -> EmeraldReady
            else -> VibrantViolet
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Laptop Bluetooth Macro Workflow",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Record mouse moves, clicks, copy/paste & typing, then repeat endlessly.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            AssistChip(
                onClick = onOpenBtRemote,
                leadingIcon = {
                    Icon(
                        imageVector = if (hidState.isReadyToSend) {
                            Icons.Rounded.BluetoothConnected
                        } else {
                            Icons.Rounded.Bluetooth
                        },
                        contentDescription = null,
                        tint = if (hidState.isReadyToSend) EmeraldReady else NeonCyanAccent,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = {
                    Text(
                        text = if (hidState.isReadyToSend) {
                            hidState.connectedHostName ?: "USB HID"
                        } else {
                            "Connect PC"
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("macro_connect_pc_chip")
            )
        }

        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = macroState.pendingName,
            onValueChange = { viewModel.setPendingMacroName(it) },
            label = { Text("Laptop Workflow Name (optional)") },
            placeholder = { Text("e.g., Data Entry Copy-Paste Loop") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("laptop_macro_name_input")
        )

        Spacer(Modifier.height(10.dp))

        // Per-Click / Action Wait Time Selector
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Timer,
                    contentDescription = null,
                    tint = NeonCyanAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Wait after each click/action",
                    style = MaterialTheme.typography.labelLarge
                )
            }
            Text(
                text = formatMacroSeconds(macroState.defaultClickDelayMs),
                style = MaterialTheme.typography.labelLarge,
                color = NeonCyanAccent,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                200L to "0.2s",
                500L to "0.5s",
                1000L to "1.0s",
                2000L to "2.0s",
                3000L to "3.0s",
                5000L to "5.0s"
            ).forEach { (ms, label) ->
                FilterChip(
                    selected = macroState.defaultClickDelayMs == ms,
                    onClick = { viewModel.setMacroDefaultClickDelay(ms) },
                    label = { Text(label) },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("macro_delay_chip_$ms")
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
                value = customDelaySecInput,
                onValueChange = { customDelaySecInput = it },
                label = { Text("Custom seconds") },
                placeholder = { Text("1.5") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier
                    .weight(1f)
                    .testTag("macro_custom_delay_input")
            )
            FilledTonalButton(
                onClick = {
                    val parsedSec = customDelaySecInput.trim().replace(",", ".").toDoubleOrNull()
                    if (parsedSec != null && parsedSec > 0.0) {
                        viewModel.setMacroDefaultClickDelay((parsedSec * 1000.0).roundToLong())
                    }
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("macro_apply_custom_delay_btn")
            ) {
                Text("Set Wait")
            }
        }

        Spacer(Modifier.height(12.dp))

        if (!macroState.isRecording) {
            Button(
                onClick = { viewModel.startMacroRecording() },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldReady),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .testTag("start_laptop_workflow_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.FiberManualRecord,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("Start Workflow", fontWeight = FontWeight.Bold)
            }
        } else {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = ObsidianContainerHigh.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.55f))
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Recording Active • ${macroState.recordedSteps.size} steps captured",
                            style = MaterialTheme.typography.labelLarge,
                            color = CrimsonAlert,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(
                            onClick = { viewModel.cancelMacroRecording() },
                            modifier = Modifier.testTag("cancel_macro_recording_btn")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cancel recording")
                        }
                    }

                    if (macroState.recordedSteps.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            macroState.recordedSteps.takeLast(12).forEachIndexed { idx, step ->
                                AssistChip(
                                    onClick = {},
                                    label = { Text("${idx + 1}. ${step.displayTitle()}") }
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "নিচের Touchpad বা Click/Copy-Paste/Type বাটন ব্যবহার করুন (অথবা 'Open Touchpad & Keys' থেকে কাজ করে Stop Workflow চাপুন)।",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Inline Mini Touchpad right inside the Recording panel
                    var miniRemX by remember { mutableFloatStateOf(0f) }
                    var miniRemY by remember { mutableFloatStateOf(0f) }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(104.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .pointerInput(Unit) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    miniRemX += dragAmount.x * 1.5f
                                    miniRemY += dragAmount.y * 1.5f
                                    val dx = miniRemX.roundToInt()
                                    val dy = miniRemY.roundToInt()
                                    if (dx != 0 || dy != 0) {
                                        miniRemX -= dx
                                        miniRemY -= dy
                                        viewModel.addManualMacroStep(PcMacroStepType.MOVE, dx = dx, dy = dy)
                                    }
                                }
                            }
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onTap = { viewModel.addManualMacroStep(PcMacroStepType.LEFT_CLICK) },
                                    onDoubleTap = { viewModel.addManualMacroStep(PcMacroStepType.DOUBLE_CLICK) }
                                )
                            }
                            .testTag("inline_macro_touchpad"),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, NeonCyanAccent.copy(alpha = 0.45f))
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.TouchApp,
                                    contentDescription = "Inline Touchpad",
                                    tint = NeonCyanAccent,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = "Touchpad: আঙুল স্লাইড = মাউস, ট্যাপ = ক্লিক",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Quick 1-tap Capture Buttons for Clicks, Copy/Paste & Keys
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AssistChip(
                            onClick = { viewModel.addManualMacroStep(PcMacroStepType.LEFT_CLICK) },
                            label = { Text("Left Click") },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                        AssistChip(
                            onClick = { viewModel.addManualMacroStep(PcMacroStepType.RIGHT_CLICK) },
                            label = { Text("Right Click") },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                        AssistChip(
                            onClick = { viewModel.addManualMacroStep(PcMacroStepType.DOUBLE_CLICK) },
                            label = { Text("Double Click") },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                        AssistChip(
                            onClick = { viewModel.addManualMacroStep(PcMacroStepType.SHORTCUT, arg = "copy") },
                            label = { Text("Copy (Ctrl+C)") },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                        AssistChip(
                            onClick = { viewModel.addManualMacroStep(PcMacroStepType.SHORTCUT, arg = "paste") },
                            label = { Text("Paste (Ctrl+V)") },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                        AssistChip(
                            onClick = { viewModel.addManualMacroStep(PcMacroStepType.SHORTCUT, arg = "select_all") },
                            label = { Text("Select All") },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                        AssistChip(
                            onClick = { viewModel.addManualMacroStep(PcMacroStepType.SPECIAL_KEY, arg = "ENTER") },
                            label = { Text("Enter") },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                        AssistChip(
                            onClick = { viewModel.addManualMacroStep(PcMacroStepType.SPECIAL_KEY, arg = "TAB") },
                            label = { Text("Tab") },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                        AssistChip(
                            onClick = { viewModel.addManualMacroStep(PcMacroStepType.SHORTCUT, arg = "alt_tab") },
                            label = { Text("Alt+Tab") },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }

                    // Inline Type Text capture
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = inlineTypeInput,
                            onValueChange = { inlineTypeInput = it },
                            label = { Text("Type text step") },
                            placeholder = { Text("Text to type on laptop") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("inline_macro_type_input")
                        )
                        FilledTonalButton(
                            onClick = {
                                if (inlineTypeInput.isNotEmpty()) {
                                    viewModel.addManualMacroStep(
                                        type = PcMacroStepType.TYPE_TEXT,
                                        arg = inlineTypeInput,
                                        pressEnter = false
                                    )
                                    inlineTypeInput = ""
                                }
                            },
                            enabled = inlineTypeInput.isNotEmpty(),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("+ Type")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onOpenBtRemote,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("open_bt_remote_for_macro_btn")
                        ) {
                            Icon(Icons.Rounded.Keyboard, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Touchpad & Keys")
                        }
                        Button(
                            onClick = {
                                viewModel.stopAndSaveMacroRecording()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("stop_laptop_workflow_button")
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Stop & Save", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (macroState.statusText.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            val isWarn = macroState.statusText.contains("নেই") ||
                macroState.statusText.contains("পাওয়া যায়নি") ||
                macroState.statusText.contains("Connect", ignoreCase = true) ||
                macroState.statusText.contains("no ", ignoreCase = true)
            val statusColor = when {
                isWarn -> CrimsonAlert
                macroState.statusText.contains("সেভ হয়েছে") || macroState.isRepeating -> EmeraldReady
                else -> NeonCyanAccent
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = statusColor.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = macroState.statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (isWarn && !hidState.isReadyToSend) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = { viewModel.reconnectLastLaptop() },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Reconnect Laptop")
                            }
                            OutlinedButton(
                                onClick = onOpenBtRemote,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Open BT Remote")
                            }
                        }
                    }
                }
            }
        }

        if (macroState.isRepeating || macroState.isRunningOnce) {
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { viewModel.stopMacroRepeatLoop() },
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .testTag("stop_repeat_workflow_global_button")
            ) {
                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Stop Repeat Workflow (${macroState.activeMacroName.orEmpty()} • Loop #${macroState.currentLoopCount})",
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    Text(
        text = "Saved Laptop Workflows (${savedMacros.size})",
        style = MaterialTheme.typography.titleMedium
    )
    if (savedMacros.isEmpty()) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            accentColor = VibrantViolet
        ) {
            Text(
                text = "এখনও কোনো ল্যাপটপ ওয়ার্কফ্লো সেভ করা নেই।",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "১) উপরে 'Start Workflow' চাপুন।\n২) মাউস মুভ, ক্লিক, Copy/Paste বা Type বাটনে কাজ করুন।\n৩) 'Stop & Save' চাপলেই এখানে #1, #2 হিসেবে সেভ হবে এবং Repeat / Sequence চালাতে পারবেন।",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    } else {
        if (!hidState.isReadyToSend) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = VibrantViolet.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, VibrantViolet.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "ল্যাপটপে চালাতে Bluetooth কানেক্ট করুন:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    FilledTonalButton(
                        onClick = { viewModel.reconnectLastLaptop() },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Connect")
                    }
                }
            }
        }
        savedMacros.forEach { macro ->
            SavedLaptopMacroCard(
                macro = macro,
                isActive = macroState.activeMacroId == macro.id,
                isRepeating = macroState.isRepeating && macroState.activeMacroId == macro.id,
                isRunningOnce = macroState.isRunningOnce && macroState.activeMacroId == macro.id,
                currentLoopCount = macroState.currentLoopCount,
                currentStepIndex = macroState.currentStepIndex,
                onRepeat = { viewModel.startMacroRepeatLoop(macro.id) },
                onStopRepeat = { viewModel.stopMacroRepeatLoop() },
                onRunOnce = { viewModel.runMacroOnce(macro.id) },
                onAddToChain = { viewModel.addWorkflowToChain(macro.id) },
                onUpdateUniformDelay = { delayMs -> viewModel.updateMacroUniformClickDelay(macro.id, delayMs) },
                onUpdateStepDelay = { stepId, delayMs -> viewModel.updateMacroStepDelay(macro.id, stepId, delayMs) },
                onAddStepToMacro = { stepType, arg -> viewModel.addStepToSavedMacro(macro.id, stepType, arg) },
                onRemoveStep = { stepId -> viewModel.removeMacroStep(macro.id, stepId) },
                onDelete = { viewModel.deleteMacro(macro.id) }
            )
        }

        WorkflowChainSection(
            savedMacros = savedMacros,
            chainItems = macroChain,
            macroState = macroState,
            onAddToChain = { macroId, gapMs -> viewModel.addWorkflowToChain(macroId, gapMs) },
            onFillSequential = { gapMs -> viewModel.fillChainWithAllWorkflows(gapMs) },
            onMoveChainItem = { idx, delta -> viewModel.moveChainItem(idx, delta) },
            onUpdateChainDelay = { entryId, gapMs -> viewModel.updateChainItemDelay(entryId, gapMs) },
            onRemoveChainItem = { entryId -> viewModel.removeChainItem(entryId) },
            onClearChain = { viewModel.clearMacroChain() },
            onRunChainOnce = { viewModel.runMacroChainOnce() },
            onRepeatChain = { viewModel.startRepeatMacroChain() },
            onStopChain = { viewModel.stopMacroRepeatLoop() }
        )
    }
}

@Composable
private fun SavedLaptopMacroCard(
    macro: PcMacroWorkflow,
    isActive: Boolean,
    isRepeating: Boolean,
    isRunningOnce: Boolean,
    currentLoopCount: Int,
    currentStepIndex: Int,
    onRepeat: () -> Unit,
    onStopRepeat: () -> Unit,
    onRunOnce: () -> Unit,
    onAddToChain: () -> Unit,
    onUpdateUniformDelay: (Long) -> Unit,
    onUpdateStepDelay: (String, Long) -> Unit,
    onAddStepToMacro: (PcMacroStepType, String) -> Unit,
    onRemoveStep: (String) -> Unit,
    onDelete: () -> Unit
) {
    var expandedSteps by remember(macro.id) { mutableStateOf(false) }
    var editingStep by remember { mutableStateOf<PcMacroStep?>(null) }

    editingStep?.let { targetStep ->
        var stepSecInput by remember(targetStep.id) {
            mutableStateOf(formatNumericSeconds(targetStep.delayAfterMs))
        }
        AlertDialog(
            onDismissRequest = { editingStep = null },
            title = { Text("Wait Time After Step") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = targetStep.displayTitle(),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    OutlinedTextField(
                        value = stepSecInput,
                        onValueChange = { stepSecInput = it },
                        label = { Text("Delay in seconds (e.g. 0.5, 1, 2.5)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val parsed = stepSecInput.trim().replace(",", ".").toDoubleOrNull()
                    if (parsed != null && parsed >= 0.03) {
                        onUpdateStepDelay(targetStep.id, (parsed * 1000.0).roundToLong())
                    }
                    editingStep = null
                }) {
                    Text("Save Delay")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingStep = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        accentColor = if (isActive) NeonCyanAccent else VibrantViolet
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = VibrantViolet.copy(alpha = 0.25f),
                border = BorderStroke(1.dp, NeonCyanAccent.copy(alpha = 0.45f))
            ) {
                Text(
                    text = "#${macro.sequenceNumber}",
                    style = MaterialTheme.typography.labelLarge,
                    color = NeonCyanAccent,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = macro.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${macro.steps.size} steps • Click wait ${formatMacroSeconds(macro.defaultClickDelayMs)} • Runs: ${macro.runCount}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onAddToChain,
                modifier = Modifier.testTag("queue_macro_${macro.id}")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add to sequence")
            }
            IconButton(
                onClick = { expandedSteps = !expandedSteps },
                modifier = Modifier.testTag("toggle_macro_steps_${macro.id}")
            ) {
                Icon(
                    imageVector = if (expandedSteps) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = "Toggle macro steps"
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_macro_${macro.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = "Delete workflow",
                    tint = CrimsonAlert
                )
            }
        }

        if (isActive) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (isRepeating) {
                    "Active Repeat • Loop #$currentLoopCount • Step $currentStepIndex/${macro.steps.size}"
                } else {
                    "Running Once • Step $currentStepIndex/${macro.steps.size}"
                },
                style = MaterialTheme.typography.labelMedium,
                color = NeonCyanAccent,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = {
                    (currentStepIndex.toFloat() / macro.steps.size.coerceAtLeast(1)).coerceIn(0f, 1f)
                },
                modifier = Modifier.fillMaxWidth(),
                color = NeonCyanAccent
            )
        }

        Spacer(Modifier.height(8.dp))

        // Uniform per-click delay stepper for quick adjustments
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Delay after clicks:",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onUpdateUniformDelay((macro.defaultClickDelayMs - 500L).coerceAtLeast(100L))
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease click delay", modifier = Modifier.size(16.dp))
                    Text("0.5s")
                }
                Text(
                    text = formatMacroSeconds(macro.defaultClickDelayMs),
                    style = MaterialTheme.typography.labelLarge,
                    color = NeonCyanAccent,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
                OutlinedButton(
                    onClick = {
                        onUpdateUniformDelay((macro.defaultClickDelayMs + 500L).coerceAtMost(60000L))
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Increase click delay", modifier = Modifier.size(16.dp))
                    Text("0.5s")
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isRepeating || isRunningOnce) {
                Button(
                    onClick = onStopRepeat,
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("stop_repeat_workflow_${macro.id}")
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Stop Repeat Workflow", fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = onRepeat,
                    modifier = Modifier
                        .weight(1.3f)
                        .heightIn(min = 48.dp)
                        .testTag("repeat_workflow_${macro.id}")
                ) {
                    Icon(Icons.Rounded.Repeat, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Repeat Workflow")
                }
                OutlinedButton(
                    onClick = onRunOnce,
                    modifier = Modifier
                        .weight(0.9f)
                        .heightIn(min = 48.dp)
                        .testTag("run_once_workflow_${macro.id}")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Run 1x")
                }
            }
        }

        if (expandedSteps) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Recorded Steps (tap timer to customize wait after any click):",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                macro.steps.forEachIndexed { idx, step ->
                    val isCurrentStep = isActive && currentStepIndex == idx + 1
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = if (isCurrentStep) {
                            NeonCyanAccent.copy(alpha = 0.16f)
                        } else {
                            ObsidianContainerHigh.copy(alpha = 0.72f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isCurrentStep) NeonCyanAccent else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${idx + 1}. ${step.displayTitle()}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = if (isCurrentStep) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            AssistChip(
                                onClick = { editingStep = step },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.Timer,
                                        contentDescription = "Edit step delay",
                                        modifier = Modifier.size(14.dp)
                                    )
                                },
                                label = { Text(formatMacroSeconds(step.delayAfterMs)) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                            IconButton(
                                onClick = { onRemoveStep(step.id) },
                                enabled = !isActive
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Remove step",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
            if (!isActive) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssistChip(
                        onClick = { onAddStepToMacro(PcMacroStepType.LEFT_CLICK, "") },
                        label = { Text("+ Left Click") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                    AssistChip(
                        onClick = { onAddStepToMacro(PcMacroStepType.SHORTCUT, "copy") },
                        label = { Text("+ Copy") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                    AssistChip(
                        onClick = { onAddStepToMacro(PcMacroStepType.SHORTCUT, "paste") },
                        label = { Text("+ Paste") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                    AssistChip(
                        onClick = { onAddStepToMacro(PcMacroStepType.SPECIAL_KEY, "ENTER") },
                        label = { Text("+ Enter") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                }
            }
        }
    }
}

private fun formatMacroSeconds(delayMs: Long): String {
    val sec = delayMs / 1000.0
    return if (delayMs % 1000L == 0L) {
        "${delayMs / 1000L}.0s"
    } else {
        String.format(Locale.US, "%.1fs", sec)
    }
}

private fun formatNumericSeconds(delayMs: Long): String {
    val sec = delayMs / 1000.0
    return if (delayMs % 1000L == 0L) {
        (delayMs / 1000L).toString()
    } else {
        String.format(Locale.US, "%.1f", sec)
    }
}
