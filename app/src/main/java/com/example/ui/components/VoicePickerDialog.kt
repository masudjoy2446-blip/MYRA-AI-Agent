package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.VOICE_PRESET_CATALOG
import com.example.core.VoiceGender
import com.example.core.VoicePresetOption
import com.example.core.resolveVoicePreset
import com.example.ui.theme.GlowRingPink
import com.example.ui.theme.NeonCyanAccent
import com.example.ui.theme.VibrantViolet

private enum class VoiceFilterTab(val label: String) {
    ALL("All (12)"),
    FEMALE("Female (6)"),
    MALE("Male (6)")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoicePickerSheet(
    selectedPresetId: String,
    isPreviewSynthesizing: Boolean = false,
    isPreviewSpeaking: Boolean = false,
    femaleVoiceLocked: Boolean = false,
    onSelectVoice: (String) -> Unit,
    onPreviewVoice: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val resolvedSelected = remember(selectedPresetId) { resolveVoicePreset(selectedPresetId) }
    var activeFilter by remember(femaleVoiceLocked) {
        mutableStateOf(if (femaleVoiceLocked) VoiceFilterTab.FEMALE else VoiceFilterTab.ALL)
    }
    var previewingId by remember { mutableStateOf<String?>(null) }

    val filteredVoices = remember(activeFilter, femaleVoiceLocked) {
        when {
            femaleVoiceLocked || activeFilter == VoiceFilterTab.FEMALE ->
                VOICE_PRESET_CATALOG.filter { it.gender == VoiceGender.FEMALE }
            activeFilter == VoiceFilterTab.MALE ->
                VOICE_PRESET_CATALOG.filter { it.gender == VoiceGender.MALE }
            else -> VOICE_PRESET_CATALOG
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 18.dp)
                .padding(bottom = 16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (femaleVoiceLocked) "Choose Female Voice" else "Choose AI Voice",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (femaleVoiceLocked) {
                            "Permanent Female Voice Lock active • Tap speaker to preview"
                        } else {
                            "Select a Female or Male voice • Tap speaker to preview"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("voice_picker_close_button"),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close voice selector",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (previewingId != null && (isPreviewSynthesizing || isPreviewSpeaking)) {
                val previewOpt = remember(previewingId) { resolveVoicePreset(previewingId) }
                val previewAccent = if (previewOpt.gender == VoiceGender.FEMALE) GlowRingPink else NeonCyanAccent
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = previewAccent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, previewAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = null,
                            tint = previewAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (isPreviewSynthesizing) {
                                "Preparing ${previewOpt.displayName} (${previewOpt.gender.label}) preview..."
                            } else {
                                "Playing ${previewOpt.displayName} (${previewOpt.gender.label}) preview..."
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            if (femaleVoiceLocked) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = GlowRingPink.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, GlowRingPink.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Female voice lock active",
                            tint = GlowRingPink,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "মেয়ে কণ্ঠ লক চালু আছে (সব অ্যাপে শুধু মেয়ে কণ্ঠ বাজবে)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            } else {
                // Filter Pills: All / Female / Male
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VoiceFilterTab.entries.forEach { tab ->
                        val selected = activeFilter == tab
                        val pillAccent = when (tab) {
                            VoiceFilterTab.FEMALE -> GlowRingPink
                            VoiceFilterTab.MALE -> NeonCyanAccent
                            VoiceFilterTab.ALL -> VibrantViolet
                        }
                        Surface(
                            onClick = { activeFilter = tab },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("voice_filter_${tab.name.lowercase()}"),
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) {
                                pillAccent.copy(alpha = 0.22f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                            },
                            border = BorderStroke(
                                width = if (selected) 1.4.dp else 1.dp,
                                color = if (selected) pillAccent else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                            )
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 390.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredVoices, key = { it.id }) { voice ->
                    VoiceOptionRowCard(
                        voice = voice,
                        isSelected = voice.id == resolvedSelected.id,
                        isPreviewing = previewingId == voice.id,
                        onSelect = {
                            onSelectVoice(voice.id)
                        },
                        onPreview = {
                            previewingId = voice.id
                            onPreviewVoice(voice.id)
                        }
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("voice_picker_done_button"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VibrantViolet,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = "Done • ${resolvedSelected.displayName} (${resolvedSelected.gender.label})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun VoiceOptionRowCard(
    voice: VoicePresetOption,
    isSelected: Boolean,
    isPreviewing: Boolean,
    onSelect: () -> Unit,
    onPreview: () -> Unit
) {
    val isFemale = voice.gender == VoiceGender.FEMALE
    val accent = if (isFemale) GlowRingPink else NeonCyanAccent

    Surface(
        onClick = onSelect,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("voice_option_${voice.geminiVoiceName.lowercase()}"),
        shape = RoundedCornerShape(18.dp),
        color = if (isSelected) {
            VibrantViolet.copy(alpha = 0.18f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.68f)
        },
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) VibrantViolet else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = CircleShape,
                color = accent.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.5f))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.RecordVoiceOver,
                        contentDescription = voice.gender.label,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = voice.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = accent.copy(alpha = 0.16f),
                        border = BorderStroke(0.8.dp, accent.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = voice.gender.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = voice.toneTag,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Audition / Preview Button (48dp touch target)
            Surface(
                onClick = onPreview,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("voice_preview_${voice.geminiVoiceName.lowercase()}"),
                shape = CircleShape,
                color = if (isPreviewing) {
                    accent.copy(alpha = 0.24f)
                } else {
                    MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)
                },
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isPreviewing) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                )
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = "Preview ${voice.displayName} voice",
                        tint = if (isPreviewing) accent else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (isSelected) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Selected voice",
                    tint = VibrantViolet,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
