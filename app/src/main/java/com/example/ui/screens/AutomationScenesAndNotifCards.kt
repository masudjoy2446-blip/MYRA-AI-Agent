package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.service.MyraNotificationListenerService
import com.example.ui.components.GlassCard
import com.example.ui.theme.EmeraldReady
import com.example.ui.theme.NeonCyanAccent
import com.example.ui.theme.VibrantViolet
import com.example.ui.theme.WarmAmberNav
import com.example.viewmodel.ControlAutomationViewModel

@Composable
fun FloatingBubbleAndWidgetCard(viewModel: ControlAutomationViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isBubbleRunning by viewModel.isBubbleRunning.collectAsStateWithLifecycle()
    var hasOverlayPermission by remember { mutableStateOf(Settings.canDrawOverlays(context)) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasOverlayPermission = Settings.canDrawOverlays(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        accentColor = NeonCyanAccent
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.BubbleChart,
                    contentDescription = "Floating Voice Bubble",
                    tint = NeonCyanAccent
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("Floating Voice Bubble", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (hasOverlayPermission) {
                            "Show draggable MYRA voice orb over WhatsApp, YouTube & any app"
                        } else {
                            "Grant 'Display over other apps' permission to enable bubble"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (hasOverlayPermission) {
                Switch(
                    checked = isBubbleRunning,
                    onCheckedChange = { viewModel.toggleFloatingBubble(context, it) },
                    modifier = Modifier.testTag("floating_bubble_switch")
                )
            } else {
                OutlinedButton(
                    onClick = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                        context.startActivity(intent)
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("allow_overlay_button")
                ) {
                    Text("Allow")
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Widgets,
                    contentDescription = "Home Screen Quick Widget",
                    tint = VibrantViolet
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("Home Screen Quick Widget", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "1-tap Voice, IR Remote, Sleep & Movie shortcuts on launcher",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { viewModel.pinHomeWidget(context) },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("pin_widget_button")
            ) {
                Text("Pin Widget")
            }
        }
    }
}

@Composable
fun SmartComboScenesCard(viewModel: ControlAutomationViewModel) {
    val scenes by viewModel.scenes.collectAsStateWithLifecycle()
    var showCreateForm by remember { mutableStateOf(false) }

    var sceneName by remember { mutableStateOf("") }
    var tvAction by remember { mutableStateOf("power") }
    var acAction by remember { mutableStateOf("on") }
    var acTempC by remember { mutableIntStateOf(25) }
    var fanAction by remember { mutableStateOf("") }
    var rgbAction by remember { mutableStateOf("") }
    var phoneVol by remember { mutableStateOf<Int?>(30) }
    var readNotif by remember { mutableStateOf(false) }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        accentColor = VibrantViolet
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = "Smart Scenes", tint = VibrantViolet)
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("Smart Combo Scenes (${scenes.size})", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "One-tap multi-device control (TV + AC + Fan + RGB + Phone)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            OutlinedButton(
                onClick = { showCreateForm = !showCreateForm },
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("toggle_create_scene_button")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (showCreateForm) "Close" else "New")
            }
        }

        AnimatedVisibility(visible = showCreateForm) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = sceneName,
                    onValueChange = { sceneName = it },
                    label = { Text("Scene Name (e.g., Study Mode / রাতের ঘুম)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("scene_name_input")
                )

                Text("TV Action", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("" to "Skip", "power" to "TV Power", "mute" to "Mute").forEach { (k, label) ->
                        FilterChip(selected = tvAction == k, onClick = { tvAction = k }, label = { Text(label) })
                    }
                }

                Text("AC Action (${acTempC}°C)", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("" to "Skip", "on" to "AC On", "off" to "AC Off").forEach { (k, label) ->
                        FilterChip(selected = acAction == k, onClick = { acAction = k }, label = { Text(label) })
                    }
                    if (acAction == "on") {
                        listOf(22, 24, 26, 28).forEach { temp ->
                            FilterChip(
                                selected = acTempC == temp,
                                onClick = { acTempC = temp },
                                label = { Text("${temp}°C") }
                            )
                        }
                    }
                }

                Text("Fan & RGB Light", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("" to "Fan Skip", "speed_2" to "Fan Med", "speed_3" to "Fan High", "power" to "Fan Power").forEach { (k, label) ->
                        FilterChip(selected = fanAction == k, onClick = { fanAction = k }, label = { Text(label) })
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("" to "Light Skip", "warm" to "Warm", "purple" to "Purple", "off" to "Light Off").forEach { (k, label) ->
                        FilterChip(selected = rgbAction == k, onClick = { rgbAction = k }, label = { Text(label) })
                    }
                }

                Text("Phone Volume", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(null to "Keep", 0 to "Silent 0%", 25 to "25%", 50 to "50%", 80 to "80%").forEach { (v, label) ->
                        FilterChip(selected = phoneVol == v, onClick = { phoneVol = v }, label = { Text(label) })
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = readNotif, onCheckedChange = { readNotif = it })
                    Text("Also summarize recent notifications", style = MaterialTheme.typography.bodySmall)
                }

                Button(
                    onClick = {
                        viewModel.saveCustomScene(
                            name = sceneName,
                            tvAction = tvAction,
                            acAction = acAction,
                            acTempC = acTempC,
                            fanAction = fanAction,
                            rgbAction = rgbAction,
                            phoneVolumePercent = phoneVol,
                            readNotifications = readNotif
                        )
                        if (sceneName.isNotBlank()) {
                            sceneName = ""
                            showCreateForm = false
                        }
                    },
                    enabled = sceneName.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("save_custom_scene_button")
                ) {
                    Text("Save Custom Scene")
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            scenes.forEach { scene ->
                val summaryParts = buildList {
                    if (scene.tvAction.isNotBlank()) add("TV ${scene.tvAction}")
                    if (scene.acAction.isNotBlank()) {
                        add(if (scene.acAction.equals("off", true)) "AC Off" else "AC ${scene.acTempC}°C")
                    }
                    if (scene.fanAction.isNotBlank()) add("Fan ${scene.fanAction}")
                    if (scene.rgbAction.isNotBlank()) add("Light ${scene.rgbAction}")
                    scene.phoneVolumePercent?.let { add("Vol $it%") }
                    if (scene.readNotifications) add("Notifs")
                }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(scene.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = summaryParts.joinToString(" • ").ifBlank { "Multi-device shortcut" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!scene.builtIn) {
                            IconButton(
                                onClick = { viewModel.deleteScene(scene.id) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("delete_scene_${scene.id}")
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete scene")
                            }
                        }
                        Button(
                            onClick = { viewModel.runScene(scene.id) },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("run_scene_${scene.id}")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Run")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SmartNotificationReaderCard(viewModel: ControlAutomationViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val notifications by viewModel.capturedNotifications.collectAsStateWithLifecycle()
    val serviceConnected by viewModel.isNotifListenerConnected.collectAsStateWithLifecycle()
    val autoSpeak by viewModel.autoSpeakNotifications.collectAsStateWithLifecycle()
    var listenerEnabled by remember {
        mutableStateOf(MyraNotificationListenerService.isPermissionEnabled(context))
    }
    var activeReplyKey by remember { mutableStateOf<String?>(null) }
    var draftReply by remember { mutableStateOf("") }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                listenerEnabled = MyraNotificationListenerService.isPermissionEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isReady = listenerEnabled || serviceConnected

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        accentColor = if (isReady) EmeraldReady else WarmAmberNav
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = "Smart Notification Reader",
                    tint = if (isReady) EmeraldReady else WarmAmberNav
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("Smart Notification Reader", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (isReady) {
                            "Active • Capturing WhatsApp, Messenger, Telegram & SMS"
                        } else {
                            "Enable Notification Access to read incoming messages & reply"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isReady) EmeraldReady else WarmAmberNav
                    )
                }
            }
            if (!isReady) {
                OutlinedButton(
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        )
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("enable_notif_listener_button")
                ) {
                    Text("Enable")
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Auto-Speak New Incoming Messages",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = autoSpeak,
                onCheckedChange = { viewModel.setAutoSpeakNotifications(it) },
                modifier = Modifier.testTag("auto_speak_notifications_switch")
            )
        }

        Spacer(Modifier.height(8.dp))

        OutlinedButton(
            onClick = { viewModel.readRecentNotificationsAloud(isBengali = true) },
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("read_notifications_aloud_button")
        ) {
            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Read Recent Notifications Aloud (${notifications.size})")
        }

        if (notifications.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                notifications.take(6).forEach { item ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${item.appLabel} • ${item.sender}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = NeonCyanAccent
                                    )
                                    Text(
                                        text = item.messageText,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                if (item.hasDirectReply) {
                                    TextButton(
                                        onClick = {
                                            activeReplyKey = if (activeReplyKey == item.key) null else item.key
                                            draftReply = ""
                                        },
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                    ) {
                                        Text(if (activeReplyKey == item.key) "Cancel" else "Reply")
                                    }
                                }
                            }
                            if (activeReplyKey == item.key) {
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedTextField(
                                        value = draftReply,
                                        onValueChange = { draftReply = it },
                                        label = { Text("Quick reply") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        onClick = {
                                            viewModel.replyToCapturedNotification(item.key, draftReply)
                                            draftReply = ""
                                            activeReplyKey = null
                                        },
                                        enabled = draftReply.isNotBlank(),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("send_notif_reply_button")
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send reply", modifier = Modifier.size(16.dp))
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
