package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.UiState
import com.example.service.VoiceStatus
import com.example.ui.components.PurpleIconBadge
import com.example.ui.components.ReadyBadge
import com.example.ui.components.VerticalAudioEqualizer
import com.example.ui.theme.GlowRingPink
import com.example.ui.theme.IconBadgePurple
import com.example.ui.theme.NeonCyanAccent
import com.example.ui.theme.VibrantViolet
import com.example.viewmodel.MyraMainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeCompanionScreen(
    viewModel: MyraMainViewModel,
    onOpenSettings: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenPersonalJson: () -> Unit,
    onOpenVision: () -> Unit,
    onOpenScreenAnalysis: () -> Unit,
    onOpenControl: () -> Unit,
    onOpenStudio: () -> Unit,
    bottomPadding: PaddingValues = PaddingValues(bottom = 96.dp)
) {
    val context = LocalContext.current
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val voiceStatus by viewModel.voiceStatus.collectAsStateWithLifecycle()
    val isVoiceSessionActive by viewModel.isVoiceSessionActive.collectAsStateWithLifecycle()
    val isVoiceMuted by viewModel.isVoiceMuted.collectAsStateWithLifecycle()
    val isMicListeningNow by viewModel.isMicListeningNow.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.partialTranscript.collectAsStateWithLifecycle()
    val isGenerating by viewModel.isGenerating.collectAsStateWithLifecycle()
    val streamingReply by viewModel.streamingReply.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val actionBanner by viewModel.actionBanner.collectAsStateWithLifecycle()
    val errorBanner by viewModel.errorBanner.collectAsStateWithLifecycle()
    val voiceError by viewModel.voiceError.collectAsStateWithLifecycle()

    var promptText by remember { mutableStateOf("") }
    var toolsSheetOpen by remember { mutableStateOf(false) }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.toggleVoiceListening()
        }
    }

    fun requestMicAndListen() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.toggleVoiceListening()
        } else {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val latestAssistantReply = remember(messagesState, streamingReply) {
        if (streamingReply.isNotBlank()) {
            streamingReply
        } else {
            (messagesState as? UiState.Success)?.data
                ?.lastOrNull { it.role == "assistant" }
                ?.content
                .orEmpty()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(8.dp))

        // Pinned Top Header (never scrolls under the status bar)
        Row(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = { toolsSheetOpen = true },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("home_menu_button"),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = "Open MYRA tools menu",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${prefs.assistantName.uppercase()} ",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 2.sp,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "AI",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 2.sp,
                        color = VibrantViolet
                    )
                }
                Text(
                    text = "YOUR AI ASSISTANT",
                    style = MaterialTheme.typography.labelSmall,
                    letterSpacing = 2.6.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                ReadyBadge(
                    text = if (isOnline) "Online • JSON Ready" else "Offline • JSON Active",
                    ready = isOnline
                )
            }

            Surface(
                onClick = onOpenSettings,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("home_settings_button"),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Settings",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottomPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(4.dp))

            // Companion Portrait + Glowing Microphone Orb Overlay
            Box(
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
                    .height(252.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(226.dp)
                        .align(Alignment.TopCenter)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_myra_avatar_1795543188183),
                        contentDescription = "${prefs.assistantName} AI Companion Portrait",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(28.dp))
                    )
                    // Smooth obsidian edge blend
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to MaterialTheme.colorScheme.background.copy(alpha = 0.25f),
                                    0.45f to Color.Transparent,
                                    0.85f to MaterialTheme.colorScheme.background.copy(alpha = 0.85f),
                                    1.0f to MaterialTheme.colorScheme.background
                                )
                            )
                    )
                }

                val isListeningOrActive = isVoiceSessionActive ||
                    voiceStatus == VoiceStatus.LISTENING ||
                    voiceStatus == VoiceStatus.WAKE_STANDBY ||
                    voiceStatus == VoiceStatus.SPEAKING

                HomeAnimatedMicOrb(
                    voiceStatus = voiceStatus,
                    isListeningOrActive = isListeningOrActive,
                    isGenerating = isGenerating,
                    rmsLevelFlow = viewModel.rmsLevel,
                    onClick = { requestMicAndListen() }
                )
            }

            Spacer(Modifier.height(10.dp))

            // Voice State Label + Vertical Equalizer Bars
            val statusHeadline = when {
                isVoiceSessionActive && isVoiceMuted -> "Microphone muted"
                isGenerating -> "Thinking..."
                voiceStatus == VoiceStatus.SPEAKING && isMicListeningNow && !isVoiceMuted -> "Speaking & listening..."
                voiceStatus == VoiceStatus.LISTENING -> "I'm listening..."
                voiceStatus == VoiceStatus.WAKE_STANDBY -> "Say \"Hey ${prefs.assistantName}\"..."
                voiceStatus == VoiceStatus.SPEAKING -> "Speaking..."
                else -> "Tap mic to speak..."
            }

            Text(
                text = statusHeadline,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground
            )

            Spacer(Modifier.height(8.dp))

            HomeEqualizerStrip(
                voiceStatus = voiceStatus,
                isGenerating = isGenerating,
                rmsLevelFlow = viewModel.rmsLevel
            )

            Spacer(Modifier.height(10.dp))

            // Hands-Free Active & 1-Tap Voice Language Strip
            Row(
                modifier = Modifier.widthIn(max = 520.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val isBangla = prefs.voiceLanguageTag.startsWith("bn", ignoreCase = true)
                Surface(
                    onClick = {
                        viewModel.setVoiceLanguage(if (isBangla) "en-US" else "bn-BD")
                    },
                    modifier = Modifier.testTag("home_voice_lang_toggle"),
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Language,
                            contentDescription = "Switch voice language",
                            tint = VibrantViolet,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (isBangla) "ভাষা: বাংলা" else "Lang: English",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (isVoiceSessionActive) {
                    Surface(
                        onClick = { viewModel.openLiveCallScreen() },
                        modifier = Modifier.testTag("home_hands_free_pill"),
                        shape = RoundedCornerShape(50),
                        color = VibrantViolet.copy(alpha = 0.2f),
                        border = BorderStroke(1.dp, NeonCyanAccent.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Live Voice On",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                onClick = { viewModel.endLiveCallSession() },
                                modifier = Modifier
                                    .size(28.dp)
                                    .testTag("home_hands_free_stop_button"),
                                shape = CircleShape,
                                color = Color(0xFFDE4B55).copy(alpha = 0.85f)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Stop,
                                        contentDescription = "End live voice session",
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (partialTranscript.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "\"$partialTranscript\"",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val feedbackMsg = errorBanner ?: voiceError ?: actionBanner
            if (!feedbackMsg.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                        .clickable { viewModel.dismissBanner() },
                    shape = RoundedCornerShape(14.dp),
                    color = if (errorBanner != null || voiceError != null) {
                        MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
                    } else {
                        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f)
                    }
                ) {
                    Text(
                        text = feedbackMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (errorBanner != null || voiceError != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Floating Glass Prompt Pill ("Ask me anything...")
            Surface(
                modifier = Modifier
                    .widthIn(max = 540.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(30.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier.size(40.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = VibrantViolet,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Spacer(Modifier.width(10.dp))

                    Box(modifier = Modifier.weight(1f)) {
                        if (promptText.isEmpty()) {
                            Text(
                                text = "Ask me anything...",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        BasicTextField(
                            value = promptText,
                            onValueChange = { promptText = it },
                            textStyle = TextStyle(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 16.sp
                            ),
                            cursorBrush = SolidColor(VibrantViolet),
                            maxLines = 2,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("home_prompt_input")
                        )
                    }

                    Spacer(Modifier.width(8.dp))

                    Surface(
                        onClick = {
                            if (promptText.isNotBlank() && !isGenerating) {
                                val text = promptText
                                promptText = ""
                                viewModel.sendPrompt(text)
                            }
                        },
                        modifier = Modifier
                            .size(46.dp)
                            .testTag("home_send_button"),
                        shape = RoundedCornerShape(16.dp),
                        color = IconBadgePurple
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Send prompt",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Quick Capability Chips (Vision, Screen, Control, Web Studio)
            Row(
                modifier = Modifier
                    .widthIn(max = 540.dp)
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickActionPill("Screen Analysis", Icons.Rounded.RemoveRedEye, onOpenScreenAnalysis, "quick_screen_analysis")
                QuickActionPill("Camera Vision", Icons.Rounded.CameraAlt, onOpenVision, "quick_camera_vision")
                QuickActionPill("Phone Control", Icons.Rounded.Tune, onOpenControl, "quick_phone_control")
                QuickActionPill("My Data (JSON)", Icons.Rounded.DataObject, onOpenPersonalJson, "quick_personal_json")
                QuickActionPill("Web Studio", Icons.Rounded.Language, onOpenStudio, "quick_web_studio")
            }

            // Latest reply snippet (tap to open full Chat stream)
            if (latestAssistantReply.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    modifier = Modifier
                        .widthIn(max = 540.dp)
                        .fillMaxWidth()
                        .clickable { onOpenChat() },
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${prefs.assistantName} • Latest Reply (tap to open Chat)",
                                style = MaterialTheme.typography.labelSmall,
                                color = VibrantViolet
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = latestAssistantReply,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { viewModel.speakText(latestAssistantReply) }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = "Speak reply",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (toolsSheetOpen) {
        ModalBottomSheet(
            onDismissRequest = { toolsSheetOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "MYRA Capabilities & Tools",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                ToolLauncherRow(
                    icon = Icons.Rounded.DataObject,
                    title = "Personal Data & Routines (JSON)",
                    subtitle = "DOB, morning/afternoon/night, food, medicine & likes",
                    onClick = { toolsSheetOpen = false; onOpenPersonalJson() }
                )
                ToolLauncherRow(
                    icon = Icons.Rounded.CameraAlt,
                    title = "Computer Vision & Camera",
                    subtitle = "CameraX live lens, scene analysis & OCR",
                    onClick = { toolsSheetOpen = false; onOpenVision() }
                )
                ToolLauncherRow(
                    icon = Icons.Rounded.RemoveRedEye,
                    title = "Screen Analysis & UI Reader",
                    subtitle = "Accessibility OCR, live screen reading & smart UI taps",
                    onClick = { toolsSheetOpen = false; onOpenScreenAnalysis() }
                )
                ToolLauncherRow(
                    icon = Icons.Rounded.Bolt,
                    title = "System Control & Automation",
                    subtitle = "Apps, volume, brightness, telemetry & workflows",
                    onClick = { toolsSheetOpen = false; onOpenControl() }
                )
                ToolLauncherRow(
                    icon = Icons.Rounded.Folder,
                    title = "Files, WhatsApp & Contacts",
                    subtitle = "Workspace manager & AI smart replies",
                    onClick = { toolsSheetOpen = false; onOpenControl() }
                )
                ToolLauncherRow(
                    icon = Icons.Rounded.Public,
                    title = "Website Studio & Live Research",
                    subtitle = "Generate HTML/CSS/JS websites & live news",
                    onClick = { toolsSheetOpen = false; onOpenStudio() }
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun QuickActionPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    testTag: String = ""
) {
    Surface(
        onClick = onClick,
        modifier = if (testTag.isNotBlank()) Modifier.testTag(testTag) else Modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = VibrantViolet,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun ToolLauncherRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PurpleIconBadge(icon = icon)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun HomeAnimatedMicOrb(
    voiceStatus: VoiceStatus,
    isListeningOrActive: Boolean,
    isGenerating: Boolean,
    rmsLevelFlow: kotlinx.coroutines.flow.StateFlow<Float>,
    onClick: () -> Unit
) {
    val animateOrb = isListeningOrActive || isGenerating
    val haloScale: Float
    val thinkingRotation: Float
    if (animateOrb) {
        val pulseTransition = rememberInfiniteTransition(label = "mic_halo")
        val animatedHalo by pulseTransition.animateFloat(
            initialValue = 1.0f,
            targetValue = 1.09f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "halo_scale"
        )
        val animatedRot by pulseTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(950, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "thinking_ring_rotation"
        )
        haloScale = animatedHalo
        thinkingRotation = if (isGenerating) animatedRot else 0f
    } else {
        haloScale = 1.0f
        thinkingRotation = 0f
    }

    val ringBrush = remember(isGenerating) {
        if (isGenerating) {
            Brush.sweepGradient(
                listOf(
                    Color.Transparent,
                    NeonCyanAccent,
                    Color.White,
                    VibrantViolet,
                    Color.Transparent
                )
            )
        } else {
            Brush.sweepGradient(
                listOf(
                    GlowRingPink,
                    VibrantViolet,
                    NeonCyanAccent,
                    GlowRingPink
                )
            )
        }
    }

    Box(
        modifier = Modifier
            .size(88.dp)
            .scale(haloScale)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag("home_mic_orb_button"),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = thinkingRotation }
                .clip(CircleShape)
                .background(ringBrush)
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface)
                .padding(4.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(
                            VibrantViolet.copy(
                                alpha = when {
                                    voiceStatus == VoiceStatus.SPEAKING -> 0.56f
                                    isListeningOrActive -> 0.45f
                                    isGenerating -> 0.36f
                                    else -> 0.22f
                                }
                            ),
                            MaterialTheme.colorScheme.surfaceVariant
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            if (voiceStatus == VoiceStatus.SPEAKING) {
                val rmsLevel by rmsLevelFlow.collectAsStateWithLifecycle()
                SpeakingOrbWaveform(
                    rmsLevel = rmsLevel,
                    modifier = Modifier
                        .size(34.dp)
                        .semantics {
                            contentDescription = "MYRA is speaking, tap to stop"
                        }
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = if (isListeningOrActive) "Stop hands-free voice" else "Start hands-free voice",
                    tint = if (voiceStatus == VoiceStatus.LISTENING) Color.White else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(32.dp)
                )
            }
        }
    }
}

@Composable
private fun HomeEqualizerStrip(
    voiceStatus: VoiceStatus,
    isGenerating: Boolean,
    rmsLevelFlow: kotlinx.coroutines.flow.StateFlow<Float>
) {
    val isActive = voiceStatus == VoiceStatus.LISTENING ||
        voiceStatus == VoiceStatus.SPEAKING ||
        voiceStatus == VoiceStatus.WAKE_STANDBY ||
        isGenerating
    val rmsLevel = if (isActive) {
        rmsLevelFlow.collectAsStateWithLifecycle().value
    } else {
        0f
    }
    VerticalAudioEqualizer(
        voiceStatus = voiceStatus,
        rmsLevel = rmsLevel,
        isGenerating = isGenerating
    )
}

@Composable
private fun SpeakingOrbWaveform(
    rmsLevel: Float,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "orb_speaking_bars")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * kotlin.math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 820, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_speaking_phase"
    )
    val barColor = Color.White
    Canvas(modifier = modifier) {
        val barCount = 5
        val gap = size.width / (barCount * 2.1f)
        val barW = gap * 1.05f
        val totalWidth = barCount * barW + (barCount - 1) * gap
        val startX = (size.width - totalWidth) / 2f
        val centerY = size.height / 2f
        val maxH = size.height * 0.88f
        val boost = (0.72f + rmsLevel * 0.28f).coerceIn(0.65f, 1.0f)

        for (i in 0 until barCount) {
            val weight = if (i == 2) 1.0f else if (i == 1 || i == 3) 0.85f else 0.62f
            val wave = kotlin.math.abs(kotlin.math.sin(phase + i * 0.85f))
            val h = (maxH * (0.28f + wave * 0.72f) * weight * boost).coerceIn(barW, maxH)
            val x = startX + i * (barW + gap)
            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, centerY - h / 2f),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}
