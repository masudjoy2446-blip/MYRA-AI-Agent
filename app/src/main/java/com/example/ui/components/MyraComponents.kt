package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.service.VoiceStatus
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.EmeraldReady
import com.example.ui.theme.GlowRingPink
import com.example.ui.theme.IconBadgePurple
import com.example.ui.theme.NavBarSurface
import com.example.ui.theme.ReadyBadgeBg
import com.example.ui.theme.VibrantViolet
import com.example.ui.theme.WarmAmberNav
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.outline,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f)
        ),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
fun PurpleIconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    containerColor: Color = IconBadgePurple,
    iconTint: Color = Color.White,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp
) {
    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(12.dp),
        color = containerColor
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
fun RoundedBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "back_button"
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .size(48.dp)
            .testTag(testTag),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun ReadyBadge(
    text: String = "Ready",
    ready: Boolean = true,
    modifier: Modifier = Modifier
) {
    val bg = if (ready) ReadyBadgeBg else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (ready) EmeraldReady else WarmAmberNav
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (ready) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = fg
            )
        }
    }
}

@Composable
fun StatusPill(
    label: String,
    active: Boolean,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    val container = if (active) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val content = if (active) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = container,
        border = BorderStroke(1.dp, content.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = content
            )
        }
    }
}

@Composable
fun VerticalAudioEqualizer(
    voiceStatus: VoiceStatus,
    rmsLevel: Float,
    isGenerating: Boolean,
    modifier: Modifier = Modifier
) {
    val isAnimating = voiceStatus == VoiceStatus.LISTENING ||
        voiceStatus == VoiceStatus.SPEAKING ||
        voiceStatus == VoiceStatus.WAKE_STANDBY ||
        isGenerating
    val phase: Float = if (isAnimating) {
        val transition = rememberInfiniteTransition(label = "eq_bars")
        val animated by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "eq_phase"
        )
        animated
    } else {
        0.8f
    }

    val activeAmp = when {
        voiceStatus == VoiceStatus.LISTENING -> (0.35f + rmsLevel * 0.65f)
        voiceStatus == VoiceStatus.SPEAKING -> 0.78f
        voiceStatus == VoiceStatus.WAKE_STANDBY -> 0.28f
        isGenerating -> 0.55f
        else -> 0.18f
    }

    val barColor = if (voiceStatus == VoiceStatus.ERROR) CrimsonAlert else VibrantViolet
    val accentColor = GlowRingPink

    Canvas(
        modifier = modifier
            .width(176.dp)
            .height(28.dp)
    ) {
        val barCount = 21
        val gap = size.width / (barCount * 2f)
        val barW = gap * 0.9f
        val maxH = size.height
        val centerY = maxH / 2f

        for (i in 0 until barCount) {
            val centerFactor = 1f - (abs(i - barCount / 2f) / (barCount / 2f)) * 0.35f
            val wave = abs(sin(phase + i * 0.55f))
            val ratio = (0.18f + wave * activeAmp * 0.82f) * centerFactor
            val h = (maxH * ratio).coerceIn(4f, maxH)
            val x = i * (barW + gap) + gap / 2f
            drawRoundRect(
                color = if (i % 3 == 0) accentColor.copy(alpha = 0.85f) else barColor.copy(alpha = 0.9f),
                topLeft = Offset(x, centerY - h / 2f),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}

@Composable
fun MyraNeuralOrbWaveform(
    voiceStatus: VoiceStatus,
    rmsLevel: Float,
    isGenerating: Boolean,
    modifier: Modifier = Modifier
) {
    val isAnimating = voiceStatus == VoiceStatus.LISTENING ||
        voiceStatus == VoiceStatus.SPEAKING ||
        voiceStatus == VoiceStatus.WAKE_STANDBY ||
        isGenerating
    val phase: Float
    val pulse: Float
    if (isAnimating) {
        val transition = rememberInfiniteTransition(label = "myra_orb")
        val animPhase by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orb_phase"
        )
        val animPulse by transition.animateFloat(
            initialValue = 0.92f,
            targetValue = 1.08f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "orb_pulse"
        )
        phase = animPhase
        pulse = animPulse
    } else {
        phase = 0.6f
        pulse = 1.0f
    }

    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary

    val activeAmp = when {
        voiceStatus == VoiceStatus.LISTENING -> (0.28f + rmsLevel * 0.72f)
        voiceStatus == VoiceStatus.SPEAKING -> 0.65f
        voiceStatus == VoiceStatus.WAKE_STANDBY -> 0.22f
        isGenerating -> 0.45f
        else -> 0.10f
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(104.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cy = h / 2f
            val cx = w / 2f

            val orbRadius = (h * 0.34f) * pulse
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = 0.28f + activeAmp * 0.22f),
                        secondary.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = orbRadius * 2.2f
                ),
                radius = orbRadius * 2.2f,
                center = Offset(cx, cy)
            )

            for (layer in 0..1) {
                val path = Path()
                val freq = if (layer == 0) 3.2f else 5.0f
                val ampPx = (h * 0.32f) * activeAmp * (if (layer == 0) 1f else 0.65f)
                val layerPhase = phase + (layer * 1.4f)
                val steps = 72
                for (i in 0..steps) {
                    val x = (i.toFloat() / steps) * w
                    val envelope = sin((i.toFloat() / steps) * PI).toFloat()
                    val yOffset = sin((i.toFloat() / steps) * freq * (2f * PI) + layerPhase).toFloat() * ampPx * envelope
                    val y = cy + yOffset
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = if (layer == 0) primary else secondary.copy(alpha = 0.8f),
                    style = Stroke(width = if (layer == 0) 3.5f else 2f, cap = StrokeCap.Round)
                )
            }

            drawCircle(
                brush = Brush.sweepGradient(listOf(primary, secondary, tertiary, primary)),
                radius = orbRadius * 0.85f,
                center = Offset(cx, cy),
                style = Stroke(width = 4f)
            )
            drawCircle(
                color = primary.copy(alpha = 0.24f),
                radius = orbRadius * 0.68f,
                center = Offset(cx, cy)
            )
        }
    }
}

@Composable
fun MetricBadge(
    title: String,
    value: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun MyraFloatingBottomBar(
    activeTabKey: String,
    onSelectTab: (String) -> Unit,
    onCenterOrbClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    0.28f to MaterialTheme.colorScheme.background.copy(alpha = 0.88f),
                    0.55f to MaterialTheme.colorScheme.background
                )
            )
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .height(66.dp),
            shape = RoundedCornerShape(34.dp),
            color = NavBarSurface.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
            shadowElevation = 12.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                BottomNavTabItem(
                    label = "Home",
                    icon = Icons.Rounded.Home,
                    selected = activeTabKey == "home",
                    onClick = { onSelectTab("home") },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("nav_home")
                )
                BottomNavTabItem(
                    label = "Chat",
                    icon = Icons.Rounded.ChatBubble,
                    selected = activeTabKey == "chat",
                    onClick = { onSelectTab("chat") },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("nav_chat")
                )
                Spacer(modifier = Modifier.width(68.dp))
                BottomNavTabItem(
                    label = "History",
                    icon = Icons.Rounded.History,
                    selected = activeTabKey == "history",
                    onClick = { onSelectTab("history") },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("nav_history")
                )
                BottomNavTabItem(
                    label = "Settings",
                    icon = Icons.Rounded.Settings,
                    selected = activeTabKey == "settings",
                    onClick = { onSelectTab("settings") },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("nav_settings")
                )
            }
        }

        // Raised centered circular AI companion avatar orb
        Box(
            modifier = Modifier
                .offset(y = (-14).dp)
                .size(66.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(WarmAmberNav, VibrantViolet, GlowRingPink)
                    )
                )
                .padding(2.5.dp)
                .clip(CircleShape)
                .clickable(onClick = onCenterOrbClick)
                .testTag("nav_center_orb"),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_myra_avatar_1795543188183),
                contentDescription = "MYRA AI Orb",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .border(1.dp, Color.Black.copy(alpha = 0.25f), CircleShape)
            )
        }
    }
}

@Composable
private fun BottomNavTabItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = if (selected) WarmAmberNav else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(21.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = tint
        )
        if (selected) {
            Spacer(Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .width(16.dp)
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(WarmAmberNav)
            )
        }
    }
}
