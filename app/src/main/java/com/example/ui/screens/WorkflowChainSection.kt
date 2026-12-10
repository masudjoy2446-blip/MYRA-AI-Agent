package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.service.PcMacroChainItem
import com.example.service.PcMacroRecorderState
import com.example.service.PcMacroWorkflow
import com.example.ui.components.GlassCard
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.NeonCyanAccent
import com.example.ui.theme.ObsidianContainerHigh
import com.example.ui.theme.VibrantViolet
import java.util.Locale
import kotlin.math.roundToLong

@Composable
fun WorkflowChainSection(
    savedMacros: List<PcMacroWorkflow>,
    chainItems: List<PcMacroChainItem>,
    macroState: PcMacroRecorderState,
    onAddToChain: (String, Long) -> Unit,
    onFillSequential: (Long) -> Unit,
    onMoveChainItem: (Int, Int) -> Unit,
    onUpdateChainDelay: (String, Long) -> Unit,
    onRemoveChainItem: (String) -> Unit,
    onClearChain: () -> Unit,
    onRunChainOnce: () -> Unit,
    onRepeatChain: () -> Unit,
    onStopChain: () -> Unit
) {
    var defaultGapMs by remember { mutableLongStateOf(2000L) }
    var editingGapItem by remember { mutableStateOf<Pair<PcMacroChainItem, PcMacroWorkflow>?>(null) }

    editingGapItem?.let { (item, wf) ->
        var gapInput by remember(item.entryId) {
            mutableStateOf(formatChainNumericSec(item.delayAfterMs))
        }
        AlertDialog(
            onDismissRequest = { editingGapItem = null },
            title = { Text("Pause After #${wf.sequenceNumber} ${wf.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "How many seconds to wait after this workflow finishes before starting the next workflow:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = gapInput,
                        onValueChange = { gapInput = it },
                        label = { Text("Wait time in seconds (e.g. 0, 2, 5.5)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val parsed = gapInput.trim().replace(",", ".").toDoubleOrNull()
                    if (parsed != null && parsed >= 0.0) {
                        onUpdateChainDelay(item.entryId, (parsed * 1000.0).roundToLong())
                    }
                    editingGapItem = null
                }) {
                    Text("Save Gap")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingGapItem = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    val macroMap = remember(savedMacros) { savedMacros.associateBy { it.id } }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        accentColor = if (macroState.isChainActive) NeonCyanAccent else VibrantViolet
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Run Workflows One After Another",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Choose execution order (1, 2, 3...) and wait gap between workflows.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (chainItems.isNotEmpty() && !macroState.isChainActive) {
                IconButton(
                    onClick = onClearChain,
                    modifier = Modifier.testTag("clear_workflow_chain_btn")
                ) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear sequence")
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Quick controls: Add All in 1,2,3,4 order + Default pause chip selector
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = { onFillSequential(defaultGapMs) },
                enabled = savedMacros.isNotEmpty() && !macroState.isChainActive,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("fill_sequential_chain_btn")
            ) {
                Icon(Icons.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add All (1 -> ${savedMacros.size})")
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = "Tap any workflow below to add to sequence (default gap ${formatChainSec(defaultGapMs)}):",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            savedMacros.forEach { wf ->
                AssistChip(
                    onClick = { onAddToChain(wf.id, defaultGapMs) },
                    enabled = !macroState.isChainActive,
                    leadingIcon = {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = {
                        Text(
                            text = "#${wf.sequenceNumber} ${wf.name}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("add_wf_to_chain_${wf.sequenceNumber}")
                )
            }
        }

        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Default gap:",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            listOf(
                0L to "0s",
                1000L to "1s",
                2000L to "2s",
                3000L to "3s",
                5000L to "5s",
                10000L to "10s"
            ).forEach { (ms, label) ->
                FilterChip(
                    selected = defaultGapMs == ms,
                    onClick = { defaultGapMs = ms },
                    label = { Text(label) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
            }
        }

        if (chainItems.isEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Sequence queue is empty. Tap 'Add All' or tap #1, #2, #3 above in the order you want them to run.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Execution Order (${chainItems.size} queued):",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(6.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                chainItems.forEachIndexed { idx, item ->
                    val wf = macroMap[item.macroId] ?: return@forEachIndexed
                    val isRunningThis = macroState.isChainActive && macroState.activeChainIndex == idx + 1

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = if (isRunningThis) {
                            NeonCyanAccent.copy(alpha = 0.16f)
                        } else {
                            ObsidianContainerHigh.copy(alpha = 0.8f)
                        },
                        border = BorderStroke(
                            1.1.dp,
                            if (isRunningThis) NeonCyanAccent else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = VibrantViolet.copy(alpha = 0.25f)
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "Step ${idx + 1}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = NeonCyanAccent,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "#${wf.sequenceNumber} ${wf.name}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (isRunningThis) {
                                                if (macroState.isChainWaiting) {
                                                    "Waiting ${formatChainSec(item.delayAfterMs)} before next..."
                                                } else {
                                                    "Running step ${macroState.currentStepIndex}/${macroState.totalSteps}..."
                                                }
                                            } else {
                                                "${wf.steps.size} actions"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isRunningThis) NeonCyanAccent else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { onMoveChainItem(idx, -1) },
                                        enabled = idx > 0 && !macroState.isChainActive
                                    ) {
                                        Icon(
                                            Icons.Rounded.KeyboardArrowUp,
                                            contentDescription = "Move earlier"
                                        )
                                    }
                                    IconButton(
                                        onClick = { onMoveChainItem(idx, 1) },
                                        enabled = idx < chainItems.lastIndex && !macroState.isChainActive
                                    ) {
                                        Icon(
                                            Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "Move later"
                                        )
                                    }
                                    IconButton(
                                        onClick = { onRemoveChainItem(item.entryId) },
                                        enabled = !macroState.isChainActive
                                    ) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "Remove from sequence"
                                        )
                                    }
                                }
                            }

                            if (isRunningThis && macroState.totalSteps > 0) {
                                LinearProgressIndicator(
                                    progress = {
                                        (macroState.currentStepIndex.toFloat() / macroState.totalSteps.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = NeonCyanAccent
                                )
                            }

                            // Between-workflow pause row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (idx < chainItems.lastIndex) {
                                        "Wait before next:"
                                    } else {
                                        "Wait before repeat:"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                AssistChip(
                                    onClick = { editingGapItem = item to wf },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.Timer,
                                            contentDescription = "Custom wait between workflows",
                                            modifier = Modifier.size(14.dp)
                                        )
                                    },
                                    label = { Text(formatChainSec(item.delayAfterMs)) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                )
                                listOf(0L to "0s", 1000L to "1s", 3000L to "3s", 5000L to "5s").forEach { (ms, lbl) ->
                                    FilterChip(
                                        selected = item.delayAfterMs == ms,
                                        onClick = { onUpdateChainDelay(item.entryId, ms) },
                                        label = { Text(lbl) },
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            if (macroState.isChainActive) {
                Button(
                    onClick = onStopChain,
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("stop_workflow_chain_btn")
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Stop Sequence (${macroState.activeChainIndex}/${macroState.totalChainItems} • Loop #${macroState.currentLoopCount})",
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onRepeatChain,
                        modifier = Modifier
                            .weight(1.25f)
                            .heightIn(min = 48.dp)
                            .testTag("repeat_workflow_chain_btn")
                    ) {
                        Icon(Icons.Rounded.Repeat, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Repeat Sequence")
                    }
                    OutlinedButton(
                        onClick = onRunChainOnce,
                        modifier = Modifier
                            .weight(0.9f)
                            .heightIn(min = 48.dp)
                            .testTag("run_once_workflow_chain_btn")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Run 1x")
                    }
                }
            }
            if (macroState.statusText.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = macroState.statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = NeonCyanAccent
                )
            }
        }
    }
}

private fun formatChainSec(delayMs: Long): String {
    val sec = delayMs / 1000.0
    return if (delayMs % 1000L == 0L) {
        "${delayMs / 1000L}.0s"
    } else {
        String.format(Locale.US, "%.1fs", sec)
    }
}

private fun formatChainNumericSec(delayMs: Long): String {
    val sec = delayMs / 1000.0
    return if (delayMs % 1000L == 0L) {
        (delayMs / 1000L).toString()
    } else {
        String.format(Locale.US, "%.1f", sec)
    }
}
