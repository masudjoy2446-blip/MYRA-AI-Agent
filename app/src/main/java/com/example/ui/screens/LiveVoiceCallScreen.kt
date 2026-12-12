package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.StopScreenShare
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.core.DailyTaskItem
import com.example.core.VoiceGender
import com.example.core.resolveVoicePreset
import com.example.data.model.AiMemory
import com.example.data.model.NewsArticle
import com.example.service.VoiceStatus
import com.example.ui.components.HudAddTaskDialog
import com.example.ui.components.HudHeadlinesSheet
import com.example.ui.components.HudMemorySheet
import com.example.ui.components.HudSoulIdentitySheet
import com.example.ui.components.HudTasksSheet
import com.example.ui.components.LiveCameraCapturePreview
import com.example.ui.components.VoicePickerSheet
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class StarPoint(
    val xFraction: Float,
    val yFraction: Float,
    val radiusPx: Float,
    val alpha: Float
)

@Composable
fun LiveVoiceCallScreen(
    assistantName: String,
    isBengali: Boolean = true,
    voiceStatus: VoiceStatus,
    isGenerating: Boolean,
    isMuted: Boolean,
    isMicListeningNow: Boolean,
    isUserSpeaking: Boolean = false,
    rmsLevel: Float,
    partialTranscript: String,
    voiceError: String?,
    newsArticles: List<NewsArticle> = emptyList(),
    newsPanelTitle: String = "Top Live Headlines",
    selectedVoicePreset: String = "Aoede - Breezy",
    isVoiceSynthesizing: Boolean = false,
    isLiveCameraOn: Boolean = false,
    isFrontCamera: Boolean = true,
    isScreenSharing: Boolean = false,
    batteryPercent: Int = 100,
    latestTranscriptReply: String = "",
    latestUserTranscript: String = "",
    hudHeadlines: List<NewsArticle> = emptyList(),
    dailyTasks: List<DailyTaskItem> = emptyList(),
    memories: List<AiMemory> = emptyList(),
    personalityId: String = "friendly",
    customSoulPrompt: String = "",
    ownerNickname: String = "",
    speechRate: Float = 1.0f,
    femaleVoiceLocked: Boolean = true,
    bengaliOnlyLocked: Boolean = true,
    activeEngineBadge: String = "GEMINI",
    onCycleEngine: () -> Unit = {},
    onCycleSpeechRate: () -> Unit = {},
    onToggleFemaleVoiceLock: () -> Unit = {},
    onQuickPrompt: (String) -> Unit = {},
    onToggleLiveCamera: () -> Unit = {},
    onSwitchCameraLens: () -> Unit = {},
    onStartScreenShare: (Int, Intent) -> Unit = { _, _ -> },
    onStopScreenShare: () -> Unit = {},
    onRefreshHeadlines: () -> Unit = {},
    onAddDailyTask: (String) -> Unit = {},
    onToggleDailyTask: (String) -> Unit = {},
    onDeleteDailyTask: (String) -> Unit = {},
    onAddMemory: (String, String) -> Unit = { _, _ -> },
    onLoadSampleMemories: () -> Unit = {},
    onToggleMemoryPinned: (AiMemory) -> Unit = {},
    onDeleteMemory: (String) -> Unit = {},
    onUpdateSoulIdentity: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onOpenChatTab: () -> Unit = {},
    onOpenSettingsTab: () -> Unit = {},
    onSelectVoice: (String) -> Unit = {},
    onPreviewVoice: (String) -> Unit = {},
    onDismissNews: () -> Unit = {},
    onOpenNewsUrl: (String) -> Unit = {},
    onToggleLanguage: () -> Unit = {},
    onInterruptSpeaking: () -> Unit = {},
    onToggleMute: () -> Unit,
    onEndCall: () -> Unit,
    onMinimize: () -> Unit,
    onDismissError: () -> Unit
) {
    BackHandler {
        onMinimize()
    }

    val context = LocalContext.current
    var voicePickerOpen by remember { mutableStateOf(false) }
    var memorySheetOpen by remember { mutableStateOf(false) }
    var soulSheetOpen by remember { mutableStateOf(false) }
    var tasksSheetOpen by remember { mutableStateOf(false) }
    var addTaskDialogOpen by remember { mutableStateOf(false) }
    var headlinesSheetOpen by remember { mutableStateOf(false) }
    var pendingSwitchAfterPerm by remember { mutableStateOf(false) }

    val resolvedVoice = remember(selectedVoicePreset) { resolveVoicePreset(selectedVoicePreset) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (pendingSwitchAfterPerm) {
                pendingSwitchAfterPerm = false
                onSwitchCameraLens()
            } else if (!isLiveCameraOn) {
                onToggleLiveCamera()
            }
        } else {
            pendingSwitchAfterPerm = false
        }
    }

    val screenShareLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            onStartScreenShare(result.resultCode, data)
        }
    }

    fun requestCameraToggle() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            onToggleLiveCamera()
        } else {
            pendingSwitchAfterPerm = false
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun requestLensSwitch() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            onSwitchCameraLens()
        } else {
            pendingSwitchAfterPerm = true
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun requestScreenShareToggle() {
        if (isScreenSharing) {
            onStopScreenShare()
        } else {
            val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            screenShareLauncher.launch(mgr.createScreenCaptureIntent())
        }
    }

    val stars = remember {
        List(44) { idx ->
            val seedA = ((idx * 73 + 19) % 97) / 97f
            val seedB = ((idx * 41 + 53) % 89) / 89f
            val radius = 1.0f + ((idx * 17) % 5) * 0.42f
            val alpha = 0.14f + ((idx * 29) % 7) * 0.05f
            StarPoint(seedA, seedB, radius, alpha)
        }
    }

    val orbStateLabel = when {
        isMuted -> if (isBengali) "মিউট" else "MUTED"
        isUserSpeaking -> if (isBengali) "শুনছি..." else "HEARING YOU"
        isGenerating -> if (isBengali) "ভাবছি..." else "THINKING"
        voiceStatus == VoiceStatus.SPEAKING -> if (isBengali) "কথা বলছি" else "SPEAKING"
        voiceStatus == VoiceStatus.WAKE_STANDBY -> if (isBengali) "প্রস্তুত" else "STANDBY"
        else -> if (isBengali) "কথা শুনছি" else "LISTENING"
    }

    val primaryGlow by animateColorAsState(
        targetValue = when {
            isMuted -> Color(0xFF64748B)
            isGenerating -> Color(0xFFF5A623)
            voiceStatus == VoiceStatus.SPEAKING -> Color(0xFFD96BF5)
            else -> Color(0xFF22D3EE)
        },
        animationSpec = tween(500),
        label = "orb_primary_glow"
    )
    val secondaryGlow by animateColorAsState(
        targetValue = when {
            isMuted -> Color(0xFF475569)
            isGenerating -> Color(0xFF8B5CF6)
            voiceStatus == VoiceStatus.SPEAKING && isMicListeningNow -> Color(0xFF38BDF8)
            voiceStatus == VoiceStatus.SPEAKING -> Color(0xFF7C3AED)
            else -> Color(0xFF2DD4BF)
        },
        animationSpec = tween(500),
        label = "orb_secondary_glow"
    )
    val tertiaryGlow by animateColorAsState(
        targetValue = when {
            isMuted -> Color(0xFF1E293B)
            isGenerating -> Color(0xFFFDE68A)
            voiceStatus == VoiceStatus.SPEAKING -> Color(0xFFF4B6FF)
            else -> Color(0xFFBAE6FD)
        },
        animationSpec = tween(500),
        label = "orb_tertiary_glow"
    )

    val pendingTaskCount = remember(dailyTasks) { dailyTasks.count { !it.isDone } }
    val rawUserLine = partialTranscript.ifBlank { latestUserTranscript }.trim()
    val displayUserLine = remember(rawUserLine, isBengali) {
        if (!isBengali || rawUserLine.isBlank()) {
            rawUserLine
        } else {
            val hasBengali = rawUserLine.any { it in '\u0980'..'\u09FF' }
            val hasForeign = rawUserLine.any { it in '\u0900'..'\u097F' || it in '\u0600'..'\u06FF' }
            val hasOnlyDigits = rawUserLine.none { it in 'A'..'Z' || it in 'a'..'z' } && rawUserLine.any { it.isDigit() }
            if (!hasForeign && (hasBengali || hasOnlyDigits)) rawUserLine else ""
        }
    }
    val filteredReply = remember(latestTranscriptReply, isBengali) {
        val trimmed = latestTranscriptReply.trim()
        if (!isBengali || trimmed.isBlank()) {
            trimmed
        } else {
            // Strip any leading English lightning status line (e.g. "⚡ Launched ...") before showing spoken Bengali reply
            val lines = trimmed.lines().filterNot { line ->
                val l = line.trim()
                l.startsWith("⚡") && l.none { it in '\u0980'..'\u09FF' }
            }
            val cleaned = lines.joinToString("\n").trim()
            val hasBengali = cleaned.any { it in '\u0980'..'\u09FF' }
            val hasForeign = cleaned.any { it in '\u0900'..'\u097F' || it in '\u0600'..'\u06FF' }
            if (!hasForeign && hasBengali) cleaned else ""
        }
    }
    val displayAssistantLine = filteredReply.ifBlank {
        when {
            isGenerating -> if (isBengali) "$assistantName উত্তর তৈরি করছে..." else "$assistantName is preparing a reply..."
            isLiveCameraOn -> if (isBengali) "লাইভ ক্যামেরা চালু আছে। আমি কী দেখছি জিজ্ঞেস করুন।" else "Live camera is active. Ask me what I see."
            isScreenSharing -> if (isBengali) "স্ক্রিন শেয়ারিং চালু আছে।" else "Screen sharing is live across your apps."
            else -> if (isBengali) "আমি প্রস্তুত আছি, বাংলায় কথা বলুন।" else "Ready to help, speak anytime."
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF060A16),
                        Color(0xFF0D1026),
                        Color(0xFF060913)
                    )
                )
            )
    ) {
        // Cosmic starfield & subtle HUD horizon grid glow
        Canvas(modifier = Modifier.fillMaxSize()) {
            stars.forEach { star ->
                drawCircle(
                    color = Color.White.copy(alpha = star.alpha),
                    radius = star.radiusPx,
                    center = Offset(size.width * star.xFraction, size.height * star.yFraction)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 1. Top HUD Header Bar: Name + Status Pill + Voice Chip + Battery Badge + Minimize
            Row(
                modifier = Modifier
                    .widthIn(max = 620.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = assistantName.uppercase(),
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.0.sp,
                        fontSize = 15.sp,
                        color = Color(0xFFE0F7FF),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = primaryGlow.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, primaryGlow.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(primaryGlow)
                            )
                            Text(
                                text = orbStateLabel,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.3.sp,
                                color = Color(0xFFE2F8FF),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                Spacer(Modifier.width(4.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val voiceAccent = if (resolvedVoice.gender == VoiceGender.FEMALE) {
                        Color(0xFFE066FF)
                    } else {
                        Color(0xFF38BDF8)
                    }
                    Surface(
                        onClick = { voicePickerOpen = true },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("live_call_voice_picker_button"),
                        shape = RoundedCornerShape(50),
                        color = Color(0xFF141E36).copy(alpha = 0.88f),
                        border = BorderStroke(1.dp, voiceAccent.copy(alpha = 0.48f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RecordVoiceOver,
                                contentDescription = "Select Male or Female voice",
                                tint = voiceAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (isBengali) {
                                    "${resolvedVoice.displayName}·${if (femaleVoiceLocked || resolvedVoice.gender == VoiceGender.FEMALE) "মেয়ে" else "ছেলে"}"
                                } else {
                                    "${resolvedVoice.displayName}·${if (femaleVoiceLocked || resolvedVoice.gender == VoiceGender.FEMALE) "F" else "M"}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFF4F1FA),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    // 1-tap Language Switch Chip (বাংলা / EN)
                    Surface(
                        onClick = onToggleLanguage,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("live_call_lang_toggle"),
                        shape = RoundedCornerShape(50),
                        color = if (isBengali) Color(0xFF0F2B24).copy(alpha = 0.90f) else Color(0xFF141E36).copy(alpha = 0.88f),
                        border = BorderStroke(
                            1.dp,
                            if (isBengali) Color(0xFF2DD4BF).copy(alpha = 0.55f) else Color(0xFF38BDF8).copy(alpha = 0.45f)
                        )
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isBengali) "বাংলা" else "EN",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isBengali) Color(0xFF99F6E4) else Color(0xFFBAE6FD),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    // Live Battery Pill
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color(0xFF0E2926).copy(alpha = 0.88f),
                        border = BorderStroke(1.dp, Color(0xFF22C55E).copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BatteryChargingFull,
                                contentDescription = "Battery $batteryPercent percent",
                                tint = Color(0xFF4ADE80),
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "$batteryPercent%",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFBBF7D0),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Surface(
                        onClick = onMinimize,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("live_call_top_minimize"),
                        shape = CircleShape,
                        color = Color(0xFF17203A).copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Minimize voice call",
                                tint = Color(0xFFE9E4F5),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }

            // 2. Top Vision Controls Row: Equal 3-column fit with zero horizontal clipping
            Row(
                modifier = Modifier
                    .widthIn(max = 620.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HudVisionPillButton(
                    icon = if (isLiveCameraOn) Icons.Rounded.VideocamOff else Icons.Rounded.Videocam,
                    label = if (isLiveCameraOn) {
                        if (isBengali) "ক্যাম বন্ধ" else "Stop Cam"
                    } else {
                        if (isBengali) "লাইভ ক্যাম" else "Live Cam"
                    },
                    contentDescription = if (isLiveCameraOn) "Stop live camera" else "Start live camera vision",
                    isActive = isLiveCameraOn,
                    activeColor = Color(0xFF22D3EE),
                    testTag = "hud_live_camera_btn",
                    modifier = Modifier.weight(1f),
                    onClick = { requestCameraToggle() }
                )

                HudVisionPillButton(
                    icon = Icons.Rounded.Cameraswitch,
                    label = if (isFrontCamera) {
                        if (isBengali) "সামনে" else "Front"
                    } else {
                        if (isBengali) "পেছনে" else "Rear"
                    },
                    contentDescription = "Switch front or rear camera lens",
                    isActive = isLiveCameraOn,
                    activeColor = Color(0xFF38BDF8),
                    testTag = "hud_camera_lens_btn",
                    modifier = Modifier.weight(1f),
                    onClick = { requestLensSwitch() }
                )

                HudVisionPillButton(
                    icon = if (isScreenSharing) Icons.Rounded.StopScreenShare else Icons.Rounded.ScreenShare,
                    label = if (isScreenSharing) {
                        if (isBengali) "শেয়ার বন্ধ" else "Stop Share"
                    } else {
                        if (isBengali) "স্ক্রিন শেয়ার" else "Share Screen"
                    },
                    contentDescription = if (isScreenSharing) "Stop live screen share" else "Share live phone screen across apps",
                    isActive = isScreenSharing,
                    activeColor = Color(0xFF2DD4BF),
                    testTag = "hud_share_screen_btn",
                    modifier = Modifier.weight(1f),
                    onClick = { requestScreenShareToggle() }
                )
            }

            // 3. Live TRANSCRIPT Card (MYRA + YOU)
            Surface(
                modifier = Modifier
                    .widthIn(max = 620.dp)
                    .fillMaxWidth()
                    .testTag("hud_transcript_card"),
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF0E172B).copy(alpha = 0.86f),
                border = BorderStroke(1.dp, Color(0xFF22D3EE).copy(alpha = 0.30f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isBengali) "কথোপকথন" else "TRANSCRIPT",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = if (isBengali) 0.4.sp else 1.2.sp,
                            color = Color(0xFF22D3EE)
                        )
                        if (isLiveCameraOn || isScreenSharing) {
                            Text(
                                text = when {
                                    isLiveCameraOn && isScreenSharing -> if (isBengali) "ক্যাম + স্ক্রিন চালু" else "CAM + SCREEN VISION"
                                    isLiveCameraOn -> if (isBengali) "ক্যামেরা ভিশন চালু" else "CAMERA VISION ACTIVE"
                                    else -> if (isBengali) "স্ক্রিন ভিশন চালু" else "SCREEN VISION ACTIVE"
                                },
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = if (isBengali) 0.3.sp else 0.8.sp,
                                color = Color(0xFF4ADE80),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = Color(0xFF38BDF8), fontWeight = FontWeight.Bold)) {
                                append("${assistantName.uppercase()}: ")
                            }
                            withStyle(SpanStyle(color = Color(0xFFE2E8F0))) {
                                append(displayAssistantLine)
                            }
                        },
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 16.sp),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (displayUserLine.isNotBlank()) {
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = Color(0xFFE066FF), fontWeight = FontWeight.Bold)) {
                                    append(if (isBengali) "আপনি: " else "YOU: ")
                                }
                                withStyle(SpanStyle(color = Color(0xFFCBD5E1))) {
                                    append(displayUserLine)
                                }
                            },
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 15.sp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // 3b. Quick Smart Voice Controls & Bengali Action Chips
            Row(
                modifier = Modifier
                    .widthIn(max = 620.dp)
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onToggleFemaleVoiceLock,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("hud_female_voice_lock_chip"),
                    shape = RoundedCornerShape(50),
                    color = if (femaleVoiceLocked) Color(0xFF2D123B).copy(alpha = 0.88f) else Color(0xFF141E36).copy(alpha = 0.85f),
                    border = BorderStroke(
                        1.dp,
                        if (femaleVoiceLocked) Color(0xFFE066FF).copy(alpha = 0.60f) else Color(0xFF334155)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Toggle female voice lock",
                            tint = if (femaleVoiceLocked) Color(0xFFE066FF) else Color(0xFF94A3B8),
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (isBengali || bengaliOnlyLocked) {
                                if (femaleVoiceLocked) "মেয়ে কণ্ঠ" else "সব কণ্ঠ"
                            } else {
                                if (femaleVoiceLocked) "Female Lock" else "All Voices"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFF4F1FA),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                Surface(
                    onClick = onCycleSpeechRate,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("hud_speech_rate_chip"),
                    shape = RoundedCornerShape(50),
                    color = Color(0xFF10192E).copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = "Cycle voice speed",
                            tint = Color(0xFF38BDF8),
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = String.format(java.util.Locale.US, "%.1fx", speechRate),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFBAE6FD),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                Surface(
                    onClick = onCycleEngine,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("hud_engine_cycle_chip"),
                    shape = RoundedCornerShape(50),
                    color = Color(0xFF141B36).copy(alpha = 0.90f),
                    border = BorderStroke(1.dp, Color(0xFFA855F7).copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "Switch active AI brain",
                            tint = Color(0xFFC084FC),
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = activeEngineBadge,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFF3E8FF),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                val quickChips = remember(isBengali, bengaliOnlyLocked) {
                    if (isBengali || bengaliOnlyLocked) {
                        listOf(
                            "ইউটিউবে গান" to "ইউটিউবে ঢুকে একটি সুন্দর গান শোনাও",
                            "সময়" to "এখন কয়টা বাজে বলো",
                            "আজকের খবর" to "আজকের প্রধান খবর বলো",
                            "স্ক্রিন দেখো" to "আমার ফোনের স্ক্রিনে কী আছে বলো"
                        )
                    } else {
                        listOf(
                            "Play Song" to "Open YouTube and play a trending song",
                            "Time" to "What time is it right now?",
                            "News" to "Tell me today's top news",
                            "Read Screen" to "What is on my phone screen right now?"
                        )
                    }
                }

                quickChips.forEachIndexed { idx, (label, promptPayload) ->
                    Surface(
                        onClick = { onQuickPrompt(promptPayload) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("hud_quick_prompt_$idx"),
                        shape = RoundedCornerShape(50),
                        color = Color(0xFF111C33).copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, Color(0xFF2DD4BF).copy(alpha = 0.38f))
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFFCCFBF1),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // 4. Center HUD Stage: Left Rail (Memory, Chat, Soul, Settings) + Glowing Orb + Camera PIP
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 620.dp)
                    .fillMaxWidth()
            ) {
                val compactHeight = maxHeight < 210.dp
                val orbSize = minOf(maxWidth * 0.44f, maxHeight * 0.72f, 185.dp).coerceAtLeast(112.dp)

                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left Tactical HUD Rail
                    Column(
                        modifier = Modifier.width(102.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HudRailShortcutButton(
                            icon = Icons.Rounded.Psychology,
                            label = if (isBengali) "মেমোরি" else "MEMORY",
                            accent = Color(0xFF22D3EE),
                            testTag = "hud_memory_btn",
                            onClick = { memorySheetOpen = true }
                        )
                        HudRailShortcutButton(
                            icon = Icons.AutoMirrored.Rounded.Chat,
                            label = if (isBengali) "চ্যাট" else "CHAT",
                            accent = Color(0xFF38BDF8),
                            testTag = "hud_chat_btn",
                            onClick = {
                                onMinimize()
                                onOpenChatTab()
                            }
                        )
                        HudRailShortcutButton(
                            icon = Icons.Rounded.AutoAwesome,
                            label = if (isBengali) "ব্যক্তিত্ব" else "SOUL",
                            accent = Color(0xFFE066FF),
                            testTag = "hud_soul_btn",
                            onClick = { soulSheetOpen = true }
                        )
                        HudRailShortcutButton(
                            icon = Icons.Rounded.Settings,
                            label = if (isBengali) "সেটিংস" else "SETTINGS",
                            accent = Color(0xFF94A3B8),
                            testTag = "hud_settings_btn",
                            onClick = {
                                onMinimize()
                                onOpenSettingsTab()
                            }
                        )
                    }

                    // Center Swirling Orb + Tap-to-Interrupt + Optional Live Camera Preview PIP
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        val canInterruptOrb = voiceStatus == VoiceStatus.SPEAKING || isGenerating
                        val canTapOrb = canInterruptOrb || !voiceError.isNullOrBlank()
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .testTag("live_call_orb_interrupt")
                                .clickable(enabled = canTapOrb) {
                                    if (canInterruptOrb) {
                                        onInterruptSpeaking()
                                    } else if (!voiceError.isNullOrBlank()) {
                                        onDismissError()
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            SwirlingPlasmaOrb(
                                primaryColor = primaryGlow,
                                secondaryColor = secondaryGlow,
                                highlightColor = tertiaryGlow,
                                rmsLevel = rmsLevel,
                                isActive = !isMuted,
                                isSpeaking = voiceStatus == VoiceStatus.SPEAKING,
                                isThinking = isGenerating,
                                orbDiameter = orbSize
                            )
                        }

                        if (voiceStatus == VoiceStatus.SPEAKING && !isLiveCameraOn && !isScreenSharing) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color(0xFF1E1338).copy(alpha = 0.86f),
                                border = BorderStroke(1.dp, Color(0xFFD96BF5).copy(alpha = 0.48f)),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 4.dp)
                            ) {
                                Text(
                                    text = if (isBengali) "থামাতে ট্যাপ করুন" else "Tap orb to interrupt",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFF4B6FF),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        if (isLiveCameraOn) {
                            LiveCameraCapturePreview(
                                isFrontCamera = isFrontCamera,
                                onSwitchLens = { requestLensSwitch() },
                                onStopCamera = onToggleLiveCamera,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(4.dp)
                                    .size(
                                        width = if (compactHeight) 88.dp else 104.dp,
                                        height = if (compactHeight) 114.dp else 138.dp
                                    )
                            )
                        } else if (isScreenSharing) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color(0xFF0A2E2B).copy(alpha = 0.90f),
                                border = BorderStroke(1.dp, Color(0xFF2DD4BF).copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CastConnected,
                                        contentDescription = "Screen sharing active",
                                        tint = Color(0xFF2DD4BF),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (isBengali) "স্ক্রিন লাইভ" else "SCREEN LIVE",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFCCFBF1),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (!voiceError.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF4C1D24).copy(alpha = 0.85f),
                    modifier = Modifier
                        .widthIn(max = 620.dp)
                        .fillMaxWidth()
                        .clickable { onDismissError() }
                ) {
                    Text(
                        text = voiceError,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFCA5A5),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            // 5. Compact Live Call Action Bar: MUTE | STOP | MINIMIZE
            Row(
                modifier = Modifier
                    .widthIn(max = 360.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CallControlCircleButton(
                    icon = if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    label = if (isMuted) {
                        if (isBengali) "আনমিউট" else "Unmute"
                    } else {
                        if (isBengali) "মিউট" else "Mute"
                    },
                    contentDescription = if (isMuted) "Unmute microphone" else "Mute microphone",
                    containerColor = if (isMuted) Color(0xFF3E355C) else Color(0xFF17203A).copy(alpha = 0.90f),
                    iconTint = Color(0xFFF4F1FA),
                    buttonSize = 50.dp,
                    testTag = "live_call_mute_button",
                    onClick = onToggleMute
                )

                CallControlCircleButton(
                    icon = Icons.Rounded.CallEnd,
                    label = if (isBengali) "বন্ধ" else "Stop",
                    contentDescription = "End live voice session",
                    containerColor = Color(0xFFDE4B55),
                    iconTint = Color.White,
                    buttonSize = 56.dp,
                    testTag = "live_call_end_button",
                    onClick = onEndCall
                )

                CallControlCircleButton(
                    icon = Icons.Rounded.KeyboardArrowDown,
                    label = if (isBengali) "ছোট করুন" else "Minimize",
                    contentDescription = "Minimize to continue listening across apps",
                    containerColor = Color(0xFF17203A).copy(alpha = 0.90f),
                    iconTint = Color(0xFFF4F1FA),
                    buttonSize = 50.dp,
                    testTag = "live_call_minimize_button",
                    onClick = onMinimize
                )
            }

            // 6. Bottom 2-Column Dashboard: TODAY HEADLINES & TODAY TASKS
            Row(
                modifier = Modifier
                    .widthIn(max = 620.dp)
                    .fillMaxWidth()
                    .height(142.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Left Card: TODAY HEADLINES
                Surface(
                    onClick = { headlinesSheetOpen = true },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .testTag("hud_headlines_card"),
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF0E172B).copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.30f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isBengali) "আজকের খবর" else "TODAY HEADLINES",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = if (isBengali) 0.3.sp else 0.9.sp,
                                color = Color(0xFF38BDF8),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                onClick = onRefreshHeadlines,
                                modifier = Modifier
                                    .size(30.dp)
                                    .testTag("hud_refresh_headlines_btn"),
                                shape = CircleShape,
                                color = Color(0xFF1A2844)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = "Refresh today headlines",
                                        tint = Color(0xFF38BDF8),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }

                        if (hudHeadlines.isEmpty()) {
                            Text(
                                text = if (isBengali) {
                                    "রিফ্রেশ চাপুন অথবা আজকের খবর জানতে বলুন।"
                                } else {
                                    "Tap refresh or ask MYRA for today's headlines."
                                },
                                fontSize = 11.sp,
                                color = Color(0xFF94A3B8),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            hudHeadlines.take(3).forEach { article ->
                                Text(
                                    text = "• ${article.title}",
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp,
                                    color = Color(0xFFE2E8F0),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Right Card: TODAY TASKS
                Surface(
                    onClick = { tasksSheetOpen = true },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .testTag("hud_tasks_card"),
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF0E172B).copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, Color(0xFF2DD4BF).copy(alpha = 0.30f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = if (isBengali) "আজকের কাজ" else "TODAY TASKS",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = if (isBengali) 0.3.sp else 0.8.sp,
                                    color = Color(0xFF2DD4BF),
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color(0xFF103A3D)
                                ) {
                                    Text(
                                        text = if (isBengali) "$pendingTaskCount বাকি" else "$pendingTaskCount left",
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF5EEAD4),
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Surface(
                                onClick = { addTaskDialogOpen = true },
                                modifier = Modifier
                                    .size(30.dp)
                                    .testTag("hud_add_task_btn"),
                                shape = CircleShape,
                                color = Color(0xFF103A3D)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = "Add today task",
                                        tint = Color(0xFF2DD4BF),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        if (dailyTasks.isEmpty()) {
                            Text(
                                text = if (isBengali) {
                                    "+ চাপুন অথবা বলুন \"কাজ যোগ করো ...\""
                                } else {
                                    "Tap + or say \"Add task ...\" to plan your day."
                                },
                                fontSize = 11.sp,
                                color = Color(0xFF94A3B8),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            dailyTasks.take(3).forEach { task ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onToggleDailyTask(task.id) }
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = if (task.isDone) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                                        contentDescription = if (task.isDone) "Completed" else "Pending",
                                        tint = if (task.isDone) Color(0xFF2DD4BF) else Color(0xFF94A3B8),
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = task.title,
                                        fontSize = 11.sp,
                                        color = if (task.isDone) Color(0xFF64748B) else Color(0xFFE2E8F0),
                                        textDecoration = if (task.isDone) TextDecoration.LineThrough else TextDecoration.None,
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

        // Voice-Triggered Floating News Overlay
        AnimatedVisibility(
            visible = newsArticles.isNotEmpty(),
            enter = fadeIn() + slideInVertically { it / 8 },
            exit = fadeOut() + slideOutVertically { it / 8 },
            modifier = Modifier
                .align(Alignment.Center)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 18.dp, vertical = 64.dp)
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .height(440.dp),
                shape = RoundedCornerShape(24.dp),
                color = Color(0xFF0B1324).copy(alpha = 0.95f),
                border = BorderStroke(1.2.dp, Color(0xFF22D3EE).copy(alpha = 0.48f))
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Newspaper,
                                contentDescription = "Live News",
                                tint = Color(0xFF22D3EE),
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = newsPanelTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFE2F8FF),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            onClick = onDismissNews,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("live_news_close_button"),
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.08f)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close news panel",
                                    tint = Color(0xFF94A3B8),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(newsArticles) { article ->
                            Surface(
                                onClick = { onOpenNewsUrl(article.url) },
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFF13223D).copy(alpha = 0.85f),
                                border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.25f))
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = article.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFF8FAFC)
                                    )
                                    if (article.snippet.isNotBlank()) {
                                        Text(
                                            text = article.snippet,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color(0xFFCBD5E1),
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = article.source,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF2DD4BF),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                            contentDescription = "Open article",
                                            tint = Color(0xFF38BDF8),
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (voicePickerOpen) {
            VoicePickerSheet(
                selectedPresetId = selectedVoicePreset,
                isPreviewSynthesizing = isVoiceSynthesizing,
                isPreviewSpeaking = voiceStatus == VoiceStatus.SPEAKING,
                femaleVoiceLocked = femaleVoiceLocked,
                onSelectVoice = onSelectVoice,
                onPreviewVoice = onPreviewVoice,
                onDismiss = { voicePickerOpen = false }
            )
        }

        if (memorySheetOpen) {
            HudMemorySheet(
                memories = memories,
                isBengali = isBengali,
                onAddMemory = onAddMemory,
                onLoadSampleMemories = onLoadSampleMemories,
                onTogglePinned = onToggleMemoryPinned,
                onDeleteMemory = onDeleteMemory,
                onDismiss = { memorySheetOpen = false }
            )
        }

        if (soulSheetOpen) {
            HudSoulIdentitySheet(
                assistantName = assistantName,
                ownerNickname = ownerNickname,
                personalityId = personalityId,
                customSoulPrompt = customSoulPrompt,
                voiceDisplayLabel = "${resolvedVoice.displayName} (${resolvedVoice.gender.label})",
                onOpenVoicePicker = { voicePickerOpen = true },
                onSave = onUpdateSoulIdentity,
                onDismiss = { soulSheetOpen = false }
            )
        }

        if (addTaskDialogOpen) {
            HudAddTaskDialog(
                onConfirm = onAddDailyTask,
                onDismiss = { addTaskDialogOpen = false }
            )
        }

        if (tasksSheetOpen) {
            HudTasksSheet(
                tasks = dailyTasks,
                onAddTask = onAddDailyTask,
                onToggleTask = onToggleDailyTask,
                onDeleteTask = onDeleteDailyTask,
                onDismiss = { tasksSheetOpen = false }
            )
        }

        if (headlinesSheetOpen) {
            HudHeadlinesSheet(
                headlines = hudHeadlines,
                onRefresh = onRefreshHeadlines,
                onOpenUrl = onOpenNewsUrl,
                onDismiss = { headlinesSheetOpen = false }
            )
        }
    }
}

@Composable
private fun HudVisionPillButton(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    isActive: Boolean,
    activeColor: Color,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag(testTag),
        shape = RoundedCornerShape(14.dp),
        color = if (isActive) activeColor.copy(alpha = 0.20f) else Color(0xFF10192E).copy(alpha = 0.88f),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) activeColor.copy(alpha = 0.85f) else Color(0xFF334155).copy(alpha = 0.70f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 7.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (isActive) activeColor else Color(0xFF94A3B8),
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.2.sp,
                color = if (isActive) Color(0xFFF8FAFC) else Color(0xFFCBD5E1),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HudRailShortcutButton(
    icon: ImageVector,
    label: String,
    accent: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag(testTag),
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF10192E).copy(alpha = 0.85f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.34f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accent,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                color = Color(0xFFE2E8F0),
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun CallControlCircleButton(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    containerColor: Color,
    iconTint: Color,
    buttonSize: Dp,
    testTag: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Surface(
            onClick = onClick,
            modifier = Modifier
                .size(buttonSize)
                .testTag(testTag),
            shape = CircleShape,
            color = containerColor,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = iconTint,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Text(
            text = label,
            fontSize = 11.sp,
            color = Color(0xFFDCD6EE),
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun SwirlingPlasmaOrb(
    primaryColor: Color,
    secondaryColor: Color,
    highlightColor: Color,
    rmsLevel: Float,
    isActive: Boolean,
    isSpeaking: Boolean,
    isThinking: Boolean,
    orbDiameter: Dp
) {
    val shouldAnimate = isActive || isSpeaking || isThinking
    val swirlAngle: Float
    val breatheScale: Float
    if (shouldAnimate) {
        val infiniteTransition = rememberInfiniteTransition(label = "plasma_orb")
        val animSwirl by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = when {
                        isThinking -> 3400
                        isSpeaking -> 4200
                        else -> 5800
                    },
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "swirl_angle"
        )
        val animBreathe by infiniteTransition.animateFloat(
            initialValue = 0.97f,
            targetValue = 1.035f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "orb_breathe"
        )
        swirlAngle = animSwirl
        breatheScale = animBreathe
    } else {
        swirlAngle = 0.4f
        breatheScale = 1.0f
    }
    val smoothRms by animateFloatAsState(
        targetValue = if (isActive) rmsLevel.coerceIn(0f, 1f) else 0f,
        animationSpec = tween(140),
        label = "smooth_rms"
    )

    val dynamicScale = (breatheScale + smoothRms * 0.065f).coerceIn(0.95f, 1.12f)
    val baseColors = remember(secondaryColor) {
        listOf(secondaryColor.copy(alpha = 0.45f), Color(0xFF1A1030), Color(0xFF0C071A))
    }
    val swirl1Colors = remember(primaryColor) {
        listOf(primaryColor.copy(alpha = 0.82f), primaryColor.copy(alpha = 0.28f), Color.Transparent)
    }
    val swirl2Colors = remember(secondaryColor) {
        listOf(secondaryColor.copy(alpha = 0.80f), secondaryColor.copy(alpha = 0.22f), Color.Transparent)
    }
    val swirl3Colors = remember(primaryColor, highlightColor) {
        listOf(highlightColor.copy(alpha = 0.56f), primaryColor.copy(alpha = 0.16f), Color.Transparent)
    }
    val specularColors = remember(highlightColor) {
        listOf(Color.White.copy(alpha = 0.92f), highlightColor.copy(alpha = 0.45f), Color.Transparent)
    }
    val rimColors = remember(primaryColor) {
        listOf(Color.Transparent, Color.Transparent, primaryColor.copy(alpha = 0.38f))
    }

    Box(
        modifier = Modifier.size(orbDiameter * 1.28f),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val haloRadius = size.minDimension / 2f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.34f + smoothRms * 0.14f),
                        secondaryColor.copy(alpha = 0.18f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = haloRadius
                ),
                radius = haloRadius,
                center = center
            )
        }

        Canvas(
            modifier = Modifier
                .size(orbDiameter)
                .scale(dynamicScale)
                .clip(CircleShape)
        ) {
            val r = size.minDimension / 2f
            val center = Offset(size.width / 2f, size.height / 2f)

            drawCircle(
                brush = Brush.radialGradient(
                    colors = baseColors,
                    center = center,
                    radius = r
                ),
                radius = r,
                center = center
            )

            val c1 = Offset(
                x = center.x + cos(swirlAngle) * r * 0.30f,
                y = center.y + sin(swirlAngle * 1.3f) * r * 0.28f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = swirl1Colors,
                    center = c1,
                    radius = r * 0.78f
                ),
                radius = r * 0.78f,
                center = c1,
                blendMode = BlendMode.Screen
            )

            val c2 = Offset(
                x = center.x + cos(-swirlAngle * 1.2f + 2.1f) * r * 0.32f,
                y = center.y + sin(-swirlAngle + 1.4f) * r * 0.30f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = swirl2Colors,
                    center = c2,
                    radius = r * 0.82f
                ),
                radius = r * 0.82f,
                center = c2,
                blendMode = BlendMode.Screen
            )

            val c3 = Offset(
                x = center.x + sin(swirlAngle * 0.8f + 3.5f) * r * 0.24f,
                y = center.y + cos(swirlAngle * 1.5f + 0.8f) * r * 0.24f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = swirl3Colors,
                    center = c3,
                    radius = r * 0.65f
                ),
                radius = r * 0.65f,
                center = c3,
                blendMode = BlendMode.Screen
            )

            val highlightCenter = Offset(
                x = center.x - r * 0.32f + cos(swirlAngle * 0.5f) * r * 0.04f,
                y = center.y - r * 0.28f + sin(swirlAngle * 0.5f) * r * 0.04f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = specularColors,
                    center = highlightCenter,
                    radius = r * 0.42f
                ),
                radius = r * 0.42f,
                center = highlightCenter,
                blendMode = BlendMode.Screen
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = rimColors,
                    center = center,
                    radius = r
                ),
                radius = r,
                center = center
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.18f),
                radius = r - 1.5f,
                center = center,
                style = Stroke(width = 2.5f)
            )
        }
    }
}
