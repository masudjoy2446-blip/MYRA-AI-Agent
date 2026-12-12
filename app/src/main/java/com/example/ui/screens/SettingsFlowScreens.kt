package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SentimentSatisfiedAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.core.AiEngine
import com.example.core.OPENROUTER_PRESET_MODELS
import com.example.core.PersonalityPreset
import com.example.core.RESPONSE_STYLE_OPTIONS
import com.example.core.VOICE_PRESET_CATALOG
import com.example.core.VoiceGender
import com.example.core.resolveVoicePreset
import com.example.core.signOutUser
import com.example.data.model.UiState
import com.example.service.GitHubUpdateService
import com.example.service.MyraAccessibilityService
import com.example.service.OpenRouterAndWebService
import com.example.service.SUPPORTED_VOICE_LANGUAGES
import com.example.service.VoiceStatus
import com.example.ui.components.PurpleIconBadge
import com.example.ui.components.ReadyBadge
import com.example.ui.components.RoundedBackButton
import com.example.ui.components.VoicePickerSheet
import com.example.ui.theme.EmeraldReady
import com.example.ui.theme.GlowRingPink
import com.example.ui.theme.IconBadgePurple
import com.example.ui.theme.NeonCyanAccent
import com.example.ui.theme.ReadyBadgeBg
import com.example.ui.theme.VibrantViolet
import com.example.viewmodel.MyraMainViewModel
import java.util.Locale

@Composable
fun SettingsMainScreen(
    viewModel: MyraMainViewModel,
    userEmail: String?,
    isOfflineGuest: Boolean = false,
    onRequestGoogleSignIn: () -> Unit = {},
    onBack: () -> Unit,
    onOpenPersonalJson: () -> Unit,
    onOpenConnections: () -> Unit,
    onOpenVoiceAndLanguage: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenControl: () -> Unit,
    onOpenVision: () -> Unit,
    onOpenStudio: () -> Unit,
    onOpenAppUpdate: () -> Unit,
    bottomBarInset: PaddingValues = PaddingValues(bottom = 96.dp)
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val personalProfile by viewModel.personalProfile.collectAsStateWithLifecycle()
    val cloudSyncStatus by viewModel.cloudSyncStatus.collectAsStateWithLifecycle()
    val gitHubUpdateStatus by viewModel.gitHubUpdateStatus.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val memoriesState by viewModel.memoriesState.collectAsStateWithLifecycle()
    val accessibilityConnected by MyraAccessibilityService.isConnected.collectAsStateWithLifecycle()

    var permRefreshTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permRefreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permSummary = remember(permRefreshTick, accessibilityConnected) {
        computePermissionSummary(context, accessibilityConnected)
    }

    val msgCount = (messagesState as? UiState.Success)?.data?.size ?: 0
    val memCount = (memoriesState as? UiState.Success)?.data?.size ?: 0
    val langLabel = SUPPORTED_VOICE_LANGUAGES.firstOrNull { it.tag == prefs.voiceLanguageTag }?.label
        ?: prefs.voiceLanguageTag

    var lookAndFeelOpen by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(bottomBarInset)
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Spacer(Modifier.height(6.dp))

            // Hero Header matching Reference Image 5
            Box(modifier = Modifier.fillMaxWidth()) {
                Image(
                    painter = painterResource(id = R.drawable.img_myra_avatar_1795543188183),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(132.dp)
                        .align(Alignment.TopEnd)
                        .clip(RoundedCornerShape(24.dp))
                )
                Box(
                    modifier = Modifier
                        .size(132.dp)
                        .align(Alignment.TopEnd)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.background,
                                    Color.Transparent
                                )
                            )
                        )
                )

                Column {
                    RoundedBackButton(onClick = onBack, testTag = "settings_back_button")
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${prefs.assistantName.uppercase()} ",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.6.sp,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "AI",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.6.sp,
                            color = VibrantViolet
                        )
                    }
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Customize your AI experience",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Identity Card
            Surface(
                onClick = onOpenVoiceAndLanguage,
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier.size(54.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        border = BorderStroke(1.5.dp, VibrantViolet)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = VibrantViolet,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${prefs.assistantName.uppercase()} AI",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Your Personal AI Assistant • ${prefs.activePersonality.title}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // AI SETTINGS Section
            SettingsSectionHeader(
                icon = Icons.Rounded.AutoAwesome,
                title = "AI SETTINGS",
                subtitle = "Configure your AI assistant"
            )
            GroupedSettingsCard {
                SettingsRowItem(
                    icon = Icons.Rounded.DataObject,
                    title = "Personal data & routines (JSON)",
                    subtitle = "DOB, morning/afternoon/night, food, medicine & likes",
                    trailing = {
                        ReadyBadge(
                            text = if (personalProfile.hasAnyData()) "Saved" else "Setup",
                            ready = personalProfile.hasAnyData()
                        )
                    },
                    onClick = onOpenPersonalJson,
                    testTag = "settings_personal_json_row"
                )
                SettingsCardDivider()
                SettingsRowItem(
                    icon = Icons.Rounded.Key,
                    title = "Connections",
                    subtitle = if (prefs.geminiApiKey.isNotBlank()) "Custom Gemini key, Groq, OpenRouter & ElevenLabs" else "Gemini AI Logic, Groq, OpenRouter & ElevenLabs",
                    trailing = {
                        ReadyBadge(text = "Ready", ready = true)
                    },
                    onClick = onOpenConnections,
                    testTag = "settings_connections_row"
                )
                SettingsCardDivider()
                val settingsResolvedVoice = remember(prefs.voicePreset) { resolveVoicePreset(prefs.voicePreset) }
                SettingsRowItem(
                    icon = Icons.Rounded.RecordVoiceOver,
                    title = "Voice & language",
                    subtitle = "${settingsResolvedVoice.displayName} (${settingsResolvedVoice.gender.label}) • $langLabel • ${String.format(Locale.US, "%.2fx", prefs.speechRate)}",
                    onClick = onOpenVoiceAndLanguage,
                    testTag = "settings_voice_row"
                )
                SettingsCardDivider()
                SettingsRowItem(
                    icon = Icons.Rounded.ChatBubble,
                    title = "Chats & memory",
                    subtitle = "$msgCount saved msgs • $memCount memories",
                    onClick = onOpenHistory,
                    testTag = "settings_history_row"
                )
            }

            // APP SETTINGS Section
            SettingsSectionHeader(
                icon = Icons.Rounded.Settings,
                title = "APP SETTINGS",
                subtitle = "Appearance and device tools"
            )
            GroupedSettingsCard {
                SettingsRowItem(
                    icon = Icons.Rounded.Palette,
                    title = "Look & feel",
                    subtitle = "${if (prefs.darkTheme) "Obsidian Dark" else "Cloud Light"} • ${if (prefs.wakeWordEnabled) "Hey MYRA On" else "Tap Mic"}",
                    onClick = { lookAndFeelOpen = true },
                    testTag = "settings_look_feel_row"
                )
                SettingsCardDivider()
                SettingsRowItem(
                    icon = Icons.Rounded.VerifiedUser,
                    title = "Permissions",
                    subtitle = "Screen Reader, mic, camera, contacts, calls, Bluetooth & system",
                    trailing = {
                        ReadyBadge(
                            text = "${permSummary.grantedCount}/${permSummary.totalCount}",
                            ready = permSummary.grantedCount == permSummary.totalCount
                        )
                    },
                    onClick = onOpenPermissions,
                    testTag = "settings_permissions_row"
                )
                SettingsCardDivider()
                SettingsRowItem(
                    icon = Icons.Rounded.Tune,
                    title = "Phone control & automation",
                    subtitle = "Volume, brightness, files, WhatsApp & workflows",
                    onClick = onOpenControl,
                    testTag = "settings_control_row"
                )
                SettingsCardDivider()
                SettingsRowItem(
                    icon = Icons.Rounded.CameraAlt,
                    title = "Vision & screen reader",
                    subtitle = "CameraX analysis & Accessibility OCR",
                    onClick = onOpenVision,
                    testTag = "settings_vision_row"
                )
                SettingsCardDivider()
                SettingsRowItem(
                    icon = Icons.Rounded.Public,
                    title = "Web Studio & live research",
                    subtitle = "Website builder & real-time news synthesis",
                    onClick = onOpenStudio,
                    testTag = "settings_studio_row"
                )
            }

            // ABOUT & ACCOUNT Section
            SettingsSectionHeader(
                icon = Icons.Rounded.Info,
                title = "ABOUT",
                subtitle = "App update, account & cloud sync"
            )
            GroupedSettingsCard {
                SettingsRowItem(
                    icon = Icons.Rounded.SystemUpdate,
                    title = "App Update (GitHub)",
                    subtitle = when {
                        gitHubUpdateStatus?.hasNewRelease == true ->
                            "নতুন আপডেট পাওয়া গেছে: ${gitHubUpdateStatus?.latestTagName} (ইনস্টল করতে ট্যাপ করুন)"
                        prefs.githubRepo.isNotBlank() ->
                            "Repo: ${prefs.githubRepo} • v${BuildConfig.VERSION_NAME}"
                        else ->
                            "GitHub রিপো যোগ করে সরাসরি অ্যাপ আপডেট করুন • v${BuildConfig.VERSION_NAME}"
                    },
                    trailing = {
                        ReadyBadge(
                            text = if (gitHubUpdateStatus?.hasNewRelease == true) {
                                "Update!"
                            } else {
                                "v${BuildConfig.VERSION_NAME}"
                            },
                            ready = gitHubUpdateStatus?.hasNewRelease == true || prefs.githubRepo.isNotBlank()
                        )
                    },
                    onClick = onOpenAppUpdate,
                    testTag = "settings_app_update_row"
                )
                SettingsCardDivider()
                SettingsRowItem(
                    icon = Icons.Rounded.Security,
                    title = if (isOfflineGuest) "Offline Local JSON Mode" else "Cloud Sync Account",
                    subtitle = if (isOfflineGuest) {
                        "Device-only JSON active (online cloud sync off)"
                    } else {
                        "${userEmail ?: "Signed in with Google"} • $cloudSyncStatus (Tap to sync)"
                    },
                    onClick = { if (!isOfflineGuest) viewModel.syncCloudVaultNow() },
                    testTag = "settings_cloud_sync_row"
                )
                SettingsCardDivider()
                if (isOfflineGuest) {
                    SettingsRowItem(
                        icon = Icons.Rounded.Login,
                        title = "Sign in with Google",
                        subtitle = "Connect account to enable cloud backup & Gemini sync",
                        onClick = onRequestGoogleSignIn,
                        testTag = "settings_signin_button"
                    )
                } else {
                    SettingsRowItem(
                        icon = Icons.AutoMirrored.Rounded.Logout,
                        title = "Sign Out",
                        subtitle = "Disconnect Google account from this device",
                        onClick = { signOutUser(credentialManager, scope) },
                        testTag = "sign_out_button"
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
        }
    }

    if (lookAndFeelOpen) {
        AlertDialog(
            onDismissRequest = { lookAndFeelOpen = false },
            title = { Text("Look & feel") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Obsidian Dark Theme")
                        Switch(checked = prefs.darkTheme, onCheckedChange = { viewModel.setDarkTheme(it) })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Hey MYRA Wake Word")
                        Switch(checked = prefs.wakeWordEnabled, onCheckedChange = { viewModel.setWakeWord(it) })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Auto-Speak Replies")
                        Switch(checked = prefs.autoSpeakReplies, onCheckedChange = { viewModel.setAutoSpeak(it) })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Offline JSON Mode")
                        Switch(
                            checked = prefs.forceOfflineMode,
                            onCheckedChange = { viewModel.setForceOfflineMode(it) },
                            modifier = Modifier.testTag("settings_offline_mode_switch")
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { lookAndFeelOpen = false }) { Text("Done") }
            }
        )
    }
}

@Composable
fun ConnectionsScreen(
    viewModel: MyraMainViewModel,
    onBack: () -> Unit,
    bottomBarInset: PaddingValues = PaddingValues(bottom = 96.dp)
) {
    val context = LocalContext.current
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val actionBanner by viewModel.actionBanner.collectAsStateWithLifecycle()
    val errorBanner by viewModel.errorBanner.collectAsStateWithLifecycle()
    val isTestingGroqKey by viewModel.isTestingGroqKey.collectAsStateWithLifecycle()
    val isTestingOpenRouterKey by viewModel.isTestingOpenRouterKey.collectAsStateWithLifecycle()

    var geminiKey by remember(prefs.geminiApiKey) { mutableStateOf(prefs.geminiApiKey) }
    var showGeminiKey by remember { mutableStateOf(false) }
    var groqKeys by remember(prefs.groqApiKeys) { mutableStateOf(prefs.groqApiKeys) }
    var showGroqKeys by remember { mutableStateOf(false) }
    var openRouterKey by remember(prefs.openRouterApiKey) { mutableStateOf(prefs.openRouterApiKey) }
    var showOpenRouterKey by remember { mutableStateOf(false) }
    var openRouterModel by remember(prefs.openRouterModel) { mutableStateOf(prefs.openRouterModel) }
    var elevenLabsKey by remember(prefs.elevenLabsApiKey) { mutableStateOf(prefs.elevenLabsApiKey) }

    val groqKeyCount = OpenRouterAndWebService.parseApiKeys(groqKeys).size

    fun openExternalUrl(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(bottomBarInset)
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundedBackButton(onClick = onBack, testTag = "connections_back_button")
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "Connections",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            Text(
                text = "${prefs.assistantName} talks and chats using Firebase Gemini AI Logic or your own API keys—stored locally and synced under your Google account so everything restores automatically on sign-in.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!actionBanner.isNullOrBlank() || !errorBanner.isNullOrBlank()) {
                val isErr = !errorBanner.isNullOrBlank()
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = if (isErr) MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
                    else MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = errorBanner ?: actionBanner.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isErr) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            // Gemini API Key & Engine Card
            ConnectionProviderCard(
                title = "Voice & Chat - Gemini AI",
                subtitle = if (prefs.geminiApiKey.isNotBlank()) {
                    "Using your saved Google AI Studio Gemini API key with auto-switching across active Gemini models."
                } else {
                    "Powers live voice, chat, vision, and web studio with auto-switching across Gemini 4 Hydrogen, 3.8 Flash, 3.5 Lite & 4 Argon."
                },
                badgeText = when {
                    prefs.selectedEngine.isGemini -> prefs.selectedEngine.displayName.removePrefix("Gemini ")
                    prefs.geminiApiKey.isNotBlank() -> "Key Ready"
                    else -> "Ready"
                },
                badgeReady = true
            ) {
                OutlinedTextField(
                    value = geminiKey,
                    onValueChange = { geminiKey = it },
                    placeholder = { Text("AIzaSy...") },
                    label = { Text("Gemini API key (optional)") },
                    visualTransformation = if (showGeminiKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showGeminiKey = !showGeminiKey }) {
                            Icon(
                                imageVector = if (showGeminiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showGeminiKey) "Hide Gemini key" else "Show Gemini key"
                            )
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gemini_key_input")
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        viewModel.saveGeminiApiKey(geminiKey, selectAsEngine = true)
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = VibrantViolet),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("save_gemini_key_button")
                ) {
                    Text("Save Gemini key", fontWeight = FontWeight.SemiBold, color = Color.White)
                }
                if (prefs.geminiApiKey.isNotBlank()) {
                    TextButton(
                        onClick = {
                            geminiKey = ""
                            viewModel.saveGeminiApiKey("")
                        },
                        modifier = Modifier
                            .align(Alignment.End)
                            .testTag("clear_gemini_key_button")
                    ) {
                        Text("Clear key & use Firebase AI Logic", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Active Gemini model (auto-switches on fallback)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                val geminiModes = listOf(
                    AiEngine.GEMINI_AUTO to "Auto (All)",
                    AiEngine.GEMINI_HYDROGEN to "4 Hydrogen",
                    AiEngine.GEMINI_FLASH to "3.8 Flash",
                    AiEngine.GEMINI_FLASH_LITE to "3.5 Lite",
                    AiEngine.GEMINI_PRO to "4 Argon Pro"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    geminiModes.forEach { (engineOption, chipLabel) ->
                        val isSelected = prefs.selectedEngine == engineOption
                        Button(
                            onClick = { viewModel.selectEngine(engineOption) },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isSelected) VibrantViolet else MaterialTheme.colorScheme.surface,
                                contentColor = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("engine_${engineOption.name.lowercase()}")
                        ) {
                            Text(chipLabel, maxLines = 1, softWrap = false)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .clickable { openExternalUrl("https://aistudio.google.com/apikey") }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Get a free key at Google AI Studio",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VibrantViolet
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = "Open Google AI Studio",
                        tint = VibrantViolet,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Groq Keys Card
            val isGroqActive = prefs.selectedEngine == AiEngine.GROQ
            ConnectionProviderCard(
                title = "Chat & Voice - Groq keys",
                subtitle = "Fast replies using Llama models on Groq. Add one or more gsk_... keys (comma or space separated).",
                badgeText = when {
                    isGroqActive && groqKeyCount > 0 -> "Active ($groqKeyCount)"
                    groqKeyCount > 0 -> "$groqKeyCount key ready"
                    else -> "Add keys"
                },
                badgeReady = groqKeyCount > 0
            ) {
                OutlinedTextField(
                    value = groqKeys,
                    onValueChange = { groqKeys = it },
                    placeholder = { Text("gsk_..., gsk_...") },
                    label = { Text("Groq API key(s)") },
                    visualTransformation = if (showGroqKeys) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showGroqKeys = !showGroqKeys }) {
                            Icon(
                                imageVector = if (showGroqKeys) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showGroqKeys) "Hide Groq keys" else "Show Groq keys"
                            )
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("groq_keys_input")
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        viewModel.saveGroqKeys(
                            keys = groqKeys,
                            selectAsEngine = true,
                            verifyConnection = true
                        )
                    },
                    enabled = !isTestingGroqKey,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = VibrantViolet),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("save_groq_keys_button")
                ) {
                    Text(
                        text = if (isTestingGroqKey) "Testing Groq..." else "Save & Test Groq keys",
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
                if (prefs.groqApiKeys.isNotBlank() && !isGroqActive) {
                    Spacer(Modifier.height(6.dp))
                    TextButton(
                        onClick = { viewModel.selectEngine(AiEngine.GROQ) },
                        modifier = Modifier
                            .align(Alignment.End)
                            .testTag("use_groq_engine_button")
                    ) {
                        Text("Switch active AI to Groq", color = EmeraldReady)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .clickable { openExternalUrl("https://console.groq.com/keys") }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Get a free key at Groq",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VibrantViolet
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = "Open Groq Console",
                        tint = VibrantViolet,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Mark-XXXIX-OR / OpenRouter Hybrid Card
            val isHybridActive = prefs.selectedEngine == AiEngine.MARK_HYBRID
            val isOpenRouterOnlyActive = prefs.selectedEngine == AiEngine.OPEN_ROUTER
            ConnectionProviderCard(
                title = "Mark-XXXIX-OR — OpenRouter Hybrid",
                subtitle = "Streaming OpenRouter LLMs (Gemini Free, Llama 3.3, DeepSeek V3, Qwen, GPT-4o Mini) paired with Gemini Voice, Live Web Grounding & Female Neural TTS.",
                badgeText = when {
                    isHybridActive -> "Hybrid Active"
                    isOpenRouterOnlyActive -> "OR Active"
                    prefs.openRouterApiKey.isNotBlank() -> "Key Ready"
                    else -> "Recommended"
                },
                badgeReady = prefs.openRouterApiKey.isNotBlank() || isHybridActive
            ) {
                OutlinedTextField(
                    value = openRouterKey,
                    onValueChange = { openRouterKey = it },
                    placeholder = { Text("sk-or-v1-...") },
                    label = { Text("OpenRouter API key") },
                    visualTransformation = if (showOpenRouterKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showOpenRouterKey = !showOpenRouterKey }) {
                            Icon(
                                imageVector = if (showOpenRouterKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showOpenRouterKey) "Hide OpenRouter key" else "Show OpenRouter key"
                            )
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("openrouter_key_input")
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = openRouterModel,
                    onValueChange = { openRouterModel = it },
                    label = { Text("Model Slug (auto-failover enabled)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("openrouter_model_input")
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OPENROUTER_PRESET_MODELS.forEach { (slug, chipLabel) ->
                        val selected = openRouterModel.trim().equals(slug, ignoreCase = true)
                        Button(
                            onClick = { openRouterModel = slug },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selected) VibrantViolet else MaterialTheme.colorScheme.surface,
                                contentColor = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(chipLabel, maxLines = 1, softWrap = false)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        viewModel.saveOpenRouterConfig(
                            apiKey = openRouterKey,
                            model = openRouterModel,
                            selectEngineAfterSave = AiEngine.MARK_HYBRID,
                            verifyConnection = true
                        )
                    },
                    enabled = !isTestingOpenRouterKey,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = VibrantViolet),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("save_openrouter_button")
                ) {
                    Text(
                        text = if (isTestingOpenRouterKey) "Testing OpenRouter..." else "Save & Activate Mark-XXXIX Hybrid",
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
                if (prefs.openRouterApiKey.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (!isHybridActive) {
                            TextButton(
                                onClick = { viewModel.selectEngine(AiEngine.MARK_HYBRID) },
                                modifier = Modifier.testTag("use_mark_hybrid_button")
                            ) {
                                Text("Use Mark-XXXIX Hybrid", color = EmeraldReady)
                            }
                        } else {
                            Spacer(Modifier.width(1.dp))
                        }
                        if (!isOpenRouterOnlyActive) {
                            TextButton(
                                onClick = { viewModel.selectEngine(AiEngine.OPEN_ROUTER) },
                                modifier = Modifier.testTag("use_openrouter_only_button")
                            ) {
                                Text("Use OpenRouter Only", color = VibrantViolet)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .clickable { openExternalUrl("https://openrouter.ai/keys") }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Get a free key at OpenRouter",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VibrantViolet
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = "Open OpenRouter Keys",
                        tint = VibrantViolet,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // ElevenLabs Card (matching Screenshot 1)
            ConnectionProviderCard(
                title = "Voice - ElevenLabs key (optional)",
                subtitle = "Lets ${prefs.assistantName} speak with an ElevenLabs voice instead of device TTS.",
                badgeText = if (elevenLabsKey.isNotBlank()) "Ready" else "Optional",
                badgeReady = elevenLabsKey.isNotBlank()
            ) {
                OutlinedTextField(
                    value = elevenLabsKey,
                    onValueChange = { elevenLabsKey = it },
                    placeholder = { Text("sk_...") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("elevenlabs_key_input")
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { viewModel.saveElevenLabsKey(elevenLabsKey) },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = VibrantViolet),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("save_elevenlabs_button")
                ) {
                    Text("Save ElevenLabs key", fontWeight = FontWeight.SemiBold, color = Color.White)
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .clickable { openExternalUrl("https://elevenlabs.io/app/settings/api-keys") }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Get a key at ElevenLabs",
                        style = MaterialTheme.typography.bodyMedium,
                        color = VibrantViolet
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = "Open ElevenLabs",
                        tint = VibrantViolet,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
fun VoiceAndLanguageScreen(
    viewModel: MyraMainViewModel,
    onBack: () -> Unit,
    onOpenPersonality: () -> Unit,
    onOpenConnections: () -> Unit,
    bottomBarInset: PaddingValues = PaddingValues(bottom = 96.dp)
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val voiceStatus by viewModel.voiceStatus.collectAsStateWithLifecycle()
    val isVoiceSynthesizing by viewModel.isVoiceSynthesizing.collectAsStateWithLifecycle()
    val resolvedVoice = remember(prefs.voicePreset) { resolveVoicePreset(prefs.voicePreset) }
    val langLabel = SUPPORTED_VOICE_LANGUAGES.firstOrNull { it.tag == prefs.voiceLanguageTag }?.label
        ?: prefs.voiceLanguageTag

    var nameDialogOpen by remember { mutableStateOf(false) }
    var langDialogOpen by remember { mutableStateOf(false) }
    var styleDialogOpen by remember { mutableStateOf(false) }
    var voiceDialogOpen by remember { mutableStateOf(false) }
    var modelDialogOpen by remember { mutableStateOf(false) }
    var speedDialogOpen by remember { mutableStateOf(false) }
    var volumeDialogOpen by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(bottomBarInset)
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundedBackButton(onClick = onBack, testTag = "voice_settings_back_button")
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "Voice & language",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            // Top Grouped Card matching Screenshot 4
            GroupedSettingsCard {
                SettingsRowItem(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "Assistant name",
                    subtitle = prefs.assistantName,
                    onClick = { nameDialogOpen = true },
                    testTag = "voice_assistant_name_row"
                )
                SettingsCardDivider()
                SettingsRowItem(
                    icon = Icons.Rounded.SentimentSatisfiedAlt,
                    title = "Personality",
                    subtitle = prefs.activePersonality.title,
                    onClick = onOpenPersonality,
                    testTag = "voice_personality_row"
                )
                SettingsCardDivider()
                SettingsRowItem(
                    icon = Icons.Rounded.Language,
                    title = "Language",
                    subtitle = langLabel,
                    onClick = { langDialogOpen = true },
                    testTag = "voice_language_row"
                )
                SettingsCardDivider()
                SettingsRowItem(
                    icon = Icons.Rounded.Lock,
                    title = "সবসময় বাংলায় কথা বলবে (Bengali Only)",
                    subtitle = if (prefs.bengaliOnlyLock) {
                        "সক্রিয় — যেকোনো অ্যাপ বা প্রশ্নে শুধু বাংলায় কথা শুনবে ও উত্তর দেবে"
                    } else {
                        "বন্ধ — স্বয়ংক্রিয়ভাবে ভাষা পরিবর্তন করতে পারে"
                    },
                    onClick = { viewModel.setBengaliOnlyLock(!prefs.bengaliOnlyLock) },
                    testTag = "voice_bengali_lock_row",
                    trailing = {
                        Switch(
                            checked = prefs.bengaliOnlyLock,
                            onCheckedChange = { viewModel.setBengaliOnlyLock(it) },
                            modifier = Modifier.testTag("voice_bengali_lock_switch")
                        )
                    }
                )
                SettingsCardDivider()
                SettingsRowItem(
                    icon = Icons.Rounded.Tune,
                    title = "Response style",
                    subtitle = prefs.responseStyle,
                    onClick = { styleDialogOpen = true },
                    testTag = "voice_response_style_row"
                )
            }

            SettingsSectionHeader(
                icon = Icons.Rounded.AutoAwesome,
                title = if (!prefs.femaleVoiceLock && resolvedVoice.gender == VoiceGender.MALE) "HOW HE SOUNDS" else "HOW SHE SOUNDS",
                subtitle = null
            )

            GroupedSettingsCard {
                SettingsRowItem(
                    icon = Icons.Rounded.Lock,
                    title = "সবসময় মেয়ে কণ্ঠ লক (Female Voice Lock)",
                    subtitle = if (prefs.femaleVoiceLock) {
                        "সক্রিয় — ইউটিউব/অন্যান্য অ্যাপ বা নোটিফিকেশনেও সবসময় মেয়ে কণ্ঠ থাকবে"
                    } else {
                        "বন্ধ — ছেলে ও মেয়ে উভয় কণ্ঠ বেছে নেওয়া যাবে"
                    },
                    onClick = { viewModel.setFemaleVoiceLock(!prefs.femaleVoiceLock) },
                    testTag = "voice_female_lock_row",
                    trailing = {
                        Switch(
                            checked = prefs.femaleVoiceLock,
                            onCheckedChange = { viewModel.setFemaleVoiceLock(it) },
                            modifier = Modifier.testTag("voice_female_lock_switch")
                        )
                    }
                )
                SettingsCardDivider()
                SettingsRowItem(
                    icon = Icons.Rounded.RecordVoiceOver,
                    title = if (prefs.femaleVoiceLock) "Voice (Female Locked)" else "Voice (Male & Female)",
                    subtitle = "${resolvedVoice.displayName} (${resolvedVoice.gender.label}) • ${resolvedVoice.toneTag}",
                    onClick = { voiceDialogOpen = true },
                    testTag = "voice_preset_row"
                )
                SettingsCardDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (prefs.femaleVoiceLock) "Quick Select (Female Voices)" else "Quick Select (Female & Male)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val quickOptions = remember(prefs.femaleVoiceLock) {
                            if (prefs.femaleVoiceLock) {
                                VOICE_PRESET_CATALOG.filter { it.gender == VoiceGender.FEMALE }
                            } else {
                                VOICE_PRESET_CATALOG
                            }
                        }
                        quickOptions.forEach { option ->
                            val selected = option.id == resolvedVoice.id
                            val accent = if (option.gender == VoiceGender.FEMALE) GlowRingPink else NeonCyanAccent
                            val genderTag = if (option.gender == VoiceGender.FEMALE) "F" else "M"
                            Surface(
                                onClick = {
                                    viewModel.setVoicePreset(option.id)
                                    viewModel.previewVoicePreset(option.id)
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("quick_voice_chip_${option.geminiVoiceName.lowercase()}"),
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) {
                                    VibrantViolet.copy(alpha = 0.22f)
                                } else {
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
                                },
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) VibrantViolet else accent.copy(alpha = 0.45f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = genderTag,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = accent
                                    )
                                    Text(
                                        text = option.displayName,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
                SettingsCardDivider()
                SettingsRowItem(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "Voice model",
                    subtitle = prefs.selectedEngine.displayName,
                    onClick = { modelDialogOpen = true }
                )
                SettingsCardDivider()
                SettingsRowItem(
                    icon = Icons.Rounded.GraphicEq,
                    title = "ElevenLabs voice",
                    subtitle = if (prefs.elevenLabsApiKey.isNotBlank()) "Ready - custom neural voice active" else "Off - using device TTS",
                    onClick = onOpenConnections
                )
                SettingsCardDivider()
                SettingsRowItem(
                    icon = Icons.Rounded.Speed,
                    title = "Speech speed",
                    subtitle = String.format(Locale.US, "%.2fx", prefs.speechRate),
                    onClick = { speedDialogOpen = true }
                )
                SettingsCardDivider()
                SettingsRowItem(
                    icon = Icons.Rounded.VolumeUp,
                    title = "Voice volume",
                    subtitle = "${prefs.voiceVolumePercent}%",
                    onClick = { volumeDialogOpen = true }
                )
            }
            Spacer(Modifier.height(10.dp))
        }
    }

    if (nameDialogOpen) {
        var draft by remember { mutableStateOf(prefs.assistantName) }
        AlertDialog(
            onDismissRequest = { nameDialogOpen = false },
            title = { Text("Assistant name") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setAssistantName(draft)
                    nameDialogOpen = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { nameDialogOpen = false }) { Text("Cancel") } }
        )
    }

    if (langDialogOpen) {
        RadioPickerDialog(
            title = "Select Language",
            options = SUPPORTED_VOICE_LANGUAGES.map { it.label to it.tag },
            selectedKey = prefs.voiceLanguageTag,
            onSelect = { tag ->
                viewModel.setVoiceLanguage(tag)
                langDialogOpen = false
            },
            onDismiss = { langDialogOpen = false }
        )
    }

    if (styleDialogOpen) {
        RadioPickerDialog(
            title = "Response Style",
            options = RESPONSE_STYLE_OPTIONS.map { it to it },
            selectedKey = prefs.responseStyle,
            onSelect = {
                viewModel.setResponseStyle(it)
                styleDialogOpen = false
            },
            onDismiss = { styleDialogOpen = false }
        )
    }

    if (voiceDialogOpen) {
        VoicePickerSheet(
            selectedPresetId = prefs.voicePreset,
            isPreviewSynthesizing = isVoiceSynthesizing,
            isPreviewSpeaking = voiceStatus == VoiceStatus.SPEAKING,
            femaleVoiceLocked = prefs.femaleVoiceLock,
            onSelectVoice = { viewModel.setVoicePreset(it) },
            onPreviewVoice = { viewModel.previewVoicePreset(it) },
            onDismiss = { voiceDialogOpen = false }
        )
    }

    if (modelDialogOpen) {
        RadioPickerDialog(
            title = "AI Voice & Chat Model",
            options = AiEngine.entries.map { it.displayName to it.id },
            selectedKey = prefs.selectedEngine.id,
            onSelect = { id ->
                AiEngine.entries.firstOrNull { it.id == id }?.let { viewModel.selectEngine(it) }
                modelDialogOpen = false
            },
            onDismiss = { modelDialogOpen = false }
        )
    }

    if (speedDialogOpen) {
        var rate by remember { mutableFloatStateOf(prefs.speechRate) }
        AlertDialog(
            onDismissRequest = { speedDialogOpen = false },
            title = { Text("Speech speed (${String.format(Locale.US, "%.2fx", rate)})") },
            text = {
                Slider(
                    value = rate,
                    onValueChange = { rate = it },
                    valueRange = 0.6f..1.8f
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setSpeechRate(rate)
                    speedDialogOpen = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { speedDialogOpen = false }) { Text("Cancel") } }
        )
    }

    if (volumeDialogOpen) {
        var vol by remember { mutableFloatStateOf(prefs.voiceVolumePercent.toFloat()) }
        AlertDialog(
            onDismissRequest = { volumeDialogOpen = false },
            title = { Text("Voice volume (${vol.toInt()}%)") },
            text = {
                Slider(
                    value = vol,
                    onValueChange = { vol = it },
                    valueRange = 0f..100f
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setVoiceVolumePercent(vol.toInt())
                    volumeDialogOpen = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { volumeDialogOpen = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun PersonalityScreen(
    viewModel: MyraMainViewModel,
    onBack: () -> Unit,
    bottomBarInset: PaddingValues = PaddingValues(bottom = 96.dp)
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    var customDialogOpen by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(bottomBarInset)
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundedBackButton(onClick = onBack, testTag = "personality_back_button")
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "Personality",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            Text(
                text = "Choose how ${prefs.assistantName} talks with you.",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Changes take effect immediately across voice and chat.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            PersonalityPreset.entries.forEach { preset ->
                val isSelected = prefs.personalityId == preset.id
                val icon = when (preset) {
                    PersonalityPreset.NORMAL -> Icons.Rounded.Person
                    PersonalityPreset.FRIENDLY -> Icons.Rounded.WbSunny
                    PersonalityPreset.PROFESSIONAL -> Icons.Rounded.Work
                    PersonalityPreset.FUNNY -> Icons.Rounded.SentimentSatisfiedAlt
                    PersonalityPreset.COMPANION -> Icons.Rounded.Favorite
                    PersonalityPreset.SWEETHEART -> Icons.Rounded.Favorite
                    PersonalityPreset.TEACHER -> Icons.Rounded.School
                    PersonalityPreset.DEVELOPER -> Icons.Rounded.Code
                    PersonalityPreset.HUNGRY -> Icons.Rounded.Restaurant
                    PersonalityPreset.NAUTANKI -> Icons.Rounded.TheaterComedy
                    PersonalityPreset.CUSTOM -> Icons.Rounded.AutoAwesome
                }

                Surface(
                    onClick = {
                        if (preset == PersonalityPreset.CUSTOM) {
                            customDialogOpen = true
                        } else {
                            viewModel.setPersonality(preset.id)
                        }
                    },
                    shape = RoundedCornerShape(18.dp),
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                    },
                    border = BorderStroke(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) VibrantViolet else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("personality_card_${preset.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PurpleIconBadge(icon = icon, size = 42.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preset.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (preset == PersonalityPreset.CUSTOM && prefs.customPersonalityPrompt.isNotBlank()) {
                                    prefs.customPersonalityPrompt
                                } else {
                                    preset.subtitle
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isSelected) {
                            Surface(
                                modifier = Modifier.size(28.dp),
                                shape = CircleShape,
                                color = VibrantViolet
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Selected",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            TextButton(
                onClick = { customDialogOpen = true },
                modifier = Modifier.align(Alignment.Start)
            ) {
                Text(
                    text = "Create your custom personality",
                    color = VibrantViolet,
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Spacer(Modifier.height(10.dp))
        }
    }

    if (customDialogOpen) {
        var customPrompt by remember { mutableStateOf(prefs.customPersonalityPrompt) }
        AlertDialog(
            onDismissRequest = { customDialogOpen = false },
            title = { Text("Custom Personality") },
            text = {
                OutlinedTextField(
                    value = customPrompt,
                    onValueChange = { customPrompt = it },
                    label = { Text("Describe how ${prefs.assistantName} should speak") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.setPersonality(PersonalityPreset.CUSTOM.id, customPrompt)
                        customDialogOpen = false
                    },
                    enabled = customPrompt.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { customDialogOpen = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingsSectionHeader(
    icon: ImageVector,
    title: String,
    subtitle: String?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 2.dp, end = 2.dp, top = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = VibrantViolet,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun GroupedSettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
    ) {
        Column(content = content)
    }
}

@Composable
private fun SettingsCardDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    )
}

@Composable
private fun SettingsRowItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PurpleIconBadge(icon = icon, size = 40.dp)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (trailing != null) {
            trailing()
            Spacer(Modifier.width(8.dp))
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ConnectionProviderCard(
    title: String,
    subtitle: String,
    badgeText: String,
    badgeReady: Boolean,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                ReadyBadge(text = badgeText, ready = badgeReady)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun RadioPickerDialog(
    title: String,
    options: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { (label, key) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(key) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = key == selectedKey, onClick = { onSelect(key) })
                        Spacer(Modifier.width(8.dp))
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

private data class PermissionSummary(
    val micAllowed: Boolean,
    val notifAllowed: Boolean,
    val contactsAllowed: Boolean,
    val callsAllowed: Boolean,
    val cameraAllowed: Boolean,
    val bluetoothAllowed: Boolean,
    val accessibilityAllowed: Boolean,
    val writeSettingsAllowed: Boolean,
    val batteryUnrestricted: Boolean,
    val overlayAllowed: Boolean,
    val notifListenerAllowed: Boolean
) {
    val totalCount: Int = 11
    val grantedCount: Int = listOf(
        micAllowed,
        notifAllowed,
        contactsAllowed,
        callsAllowed,
        cameraAllowed,
        bluetoothAllowed,
        accessibilityAllowed,
        writeSettingsAllowed,
        batteryUnrestricted,
        overlayAllowed,
        notifListenerAllowed
    ).count { it }
}

private fun Context.isPermGranted(perm: String): Boolean {
    return ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED
}

private fun Context.findActivity(): Activity? {
    var cur: Context? = this
    while (cur is ContextWrapper) {
        if (cur is Activity) return cur
        cur = cur.baseContext
    }
    return null
}

private fun computePermissionSummary(
    context: Context,
    accessibilityAllowed: Boolean
): PermissionSummary {
    val micAllowed = context.isPermGranted(Manifest.permission.RECORD_AUDIO)
    val notifAllowed = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.isPermGranted(Manifest.permission.POST_NOTIFICATIONS))
    val contactsAllowed = context.isPermGranted(Manifest.permission.READ_CONTACTS)
    val callsAllowed = context.isPermGranted(Manifest.permission.CALL_PHONE)
    val cameraAllowed = context.isPermGranted(Manifest.permission.CAMERA)
    val bluetoothAllowed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.isPermGranted(Manifest.permission.BLUETOOTH_CONNECT) &&
            context.isPermGranted(Manifest.permission.BLUETOOTH_SCAN) &&
            context.isPermGranted(Manifest.permission.BLUETOOTH_ADVERTISE)
    } else {
        context.isPermGranted(Manifest.permission.ACCESS_FINE_LOCATION)
    }
    val writeSettingsAllowed = Settings.System.canWrite(context)
    val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val batteryUnrestricted = powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
    val overlayAllowed = Settings.canDrawOverlays(context)
    val notifListenerAllowed = NotificationManagerCompat.getEnabledListenerPackages(context)
        .contains(context.packageName)

    return PermissionSummary(
        micAllowed = micAllowed,
        notifAllowed = notifAllowed,
        contactsAllowed = contactsAllowed,
        callsAllowed = callsAllowed,
        cameraAllowed = cameraAllowed,
        bluetoothAllowed = bluetoothAllowed,
        accessibilityAllowed = accessibilityAllowed,
        writeSettingsAllowed = writeSettingsAllowed,
        batteryUnrestricted = batteryUnrestricted,
        overlayAllowed = overlayAllowed,
        notifListenerAllowed = notifListenerAllowed
    )
}

private fun allRuntimePermissionsForDevice(): List<String> = buildList {
    add(Manifest.permission.RECORD_AUDIO)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        add(Manifest.permission.POST_NOTIFICATIONS)
    }
    add(Manifest.permission.READ_CONTACTS)
    add(Manifest.permission.CALL_PHONE)
    add(Manifest.permission.CAMERA)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        add(Manifest.permission.BLUETOOTH_CONNECT)
        add(Manifest.permission.BLUETOOTH_SCAN)
        add(Manifest.permission.BLUETOOTH_ADVERTISE)
    } else {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
    }
}

@Composable
fun PermissionsScreen(
    viewModel: MyraMainViewModel,
    onBack: () -> Unit,
    bottomBarInset: PaddingValues = PaddingValues(bottom = 96.dp)
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val accessibilityAllowed by MyraAccessibilityService.isConnected.collectAsStateWithLifecycle()

    var refreshTick by remember { mutableIntStateOf(0) }
    var pendingSinglePerm by remember { mutableStateOf<String?>(null) }
    var hadRationaleBeforeLaunch by remember { mutableStateOf(false) }
    var permanentlyDeniedPerms by remember { mutableStateOf<Set<String>>(emptySet()) }
    var statusNotice by remember { mutableStateOf<String?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun openAppDetailsSettings(ctx: Context) {
        try {
            ctx.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", ctx.packageName, null)
                }
            )
        } catch (_: Exception) {
        }
    }

    fun openNotificationSettings(ctx: Context) {
        try {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
            }
            ctx.startActivity(intent)
        } catch (_: Exception) {
            openAppDetailsSettings(ctx)
        }
    }

    fun openAccessibilitySettings(ctx: Context) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (_: Exception) {
            openAppDetailsSettings(ctx)
        }
    }

    fun openWriteSettings(ctx: Context) {
        try {
            ctx.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    Uri.parse("package:${ctx.packageName}")
                )
            )
        } catch (_: Exception) {
            openAppDetailsSettings(ctx)
        }
    }

    fun openBatterySettings(ctx: Context) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (_: Exception) {
            openAppDetailsSettings(ctx)
        }
    }

    fun openBluetoothSettings(ctx: Context) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        } catch (_: Exception) {
            openAppDetailsSettings(ctx)
        }
    }

    fun openOverlaySettings(ctx: Context) {
        try {
            ctx.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${ctx.packageName}")
                )
            )
        } catch (_: Exception) {
            openAppDetailsSettings(ctx)
        }
    }

    fun openNotificationListenerSettings(ctx: Context) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (_: Exception) {
            openAppDetailsSettings(ctx)
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val perm = pendingSinglePerm
        pendingSinglePerm = null
        if (granted && perm != null) {
            permanentlyDeniedPerms = permanentlyDeniedPerms - perm
            statusNotice = null
        } else if (!granted && perm != null) {
            val rationaleAfter = activity?.let {
                ActivityCompat.shouldShowRequestPermissionRationale(it, perm)
            } == true
            if (!hadRationaleBeforeLaunch && !rationaleAfter) {
                permanentlyDeniedPerms = permanentlyDeniedPerms + perm
                statusNotice = "Permission was previously blocked. Opened App Settings so you can enable it."
                openAppDetailsSettings(context)
            }
        }
        refreshTick++
    }

    val multiPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val newlyGranted = results.filterValues { it }.keys
        if (newlyGranted.isNotEmpty()) {
            permanentlyDeniedPerms = permanentlyDeniedPerms - newlyGranted
        }
        val deniedList = results.filterValues { !it }.keys
        if (deniedList.isNotEmpty()) {
            val blocked = deniedList.filter { perm ->
                val rationale = activity?.let {
                    ActivityCompat.shouldShowRequestPermissionRationale(it, perm)
                } == true
                !rationale
            }
            if (blocked.isNotEmpty() && blocked.size == deniedList.size) {
                permanentlyDeniedPerms = permanentlyDeniedPerms + blocked
                statusNotice = "Some permissions are blocked by Android. Tap 'App Info & All Permissions' to allow them."
            }
        } else {
            statusNotice = "All requested app permissions have been enabled."
        }
        refreshTick++
    }

    fun requestSinglePermission(perm: String) {
        if (perm in permanentlyDeniedPerms) {
            openAppDetailsSettings(context)
            return
        }
        pendingSinglePerm = perm
        hadRationaleBeforeLaunch = activity?.let {
            ActivityCompat.shouldShowRequestPermissionRationale(it, perm)
        } == true
        permLauncher.launch(perm)
    }

    val summary = remember(refreshTick, accessibilityAllowed) {
        computePermissionSummary(context, accessibilityAllowed)
    }

    val missingRuntimePerms = remember(refreshTick) {
        allRuntimePermissionsForDevice().filter { !context.isPermGranted(it) }
    }

    val progressFraction = summary.grantedCount.toFloat() / summary.totalCount.toFloat()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(bottomBarInset)
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundedBackButton(onClick = onBack, testTag = "permissions_back_button")
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Permissions",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "One-stop setup for Screen Reader & all app access",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Summary & One-Tap Grant Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (summary.grantedCount == summary.totalCount) {
                        EmeraldReady.copy(alpha = 0.45f)
                    } else {
                        VibrantViolet.copy(alpha = 0.45f)
                    }
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${summary.grantedCount} of ${summary.totalCount} Permissions Ready",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        ReadyBadge(
                            text = if (summary.grantedCount == summary.totalCount) "All Ready" else "Setup Needed",
                            ready = summary.grantedCount == summary.totalCount
                        )
                    }
                    LinearProgressIndicator(
                        progress = { progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(50)),
                        color = if (summary.grantedCount == summary.totalCount) EmeraldReady else VibrantViolet,
                        trackColor = MaterialTheme.colorScheme.surface
                    )
                    Text(
                        text = "Enable runtime permissions with one tap, then turn on Screen Reader Accessibility & system toggles below for full automation.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (missingRuntimePerms.isNotEmpty()) {
                        Button(
                            onClick = { multiPermLauncher.launch(missingRuntimePerms.toTypedArray()) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("grant_all_permissions_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = VibrantViolet)
                        ) {
                            Icon(Icons.Rounded.VerifiedUser, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Grant All App Permissions (${missingRuntimePerms.size})",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    if (!summary.accessibilityAllowed) {
                        OutlinedButton(
                            onClick = { openAccessibilitySettings(context) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("quick_enable_accessibility_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.AccessibilityNew, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Enable Screen Reader (Accessibility)",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    if (!statusNotice.isNullOrBlank()) {
                        Text(
                            text = statusNotice.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = NeonCyanAccent
                        )
                    }
                }
            }

            // 1. SCREEN READER & SYSTEM ACCESS Section
            SettingsSectionHeader(
                icon = Icons.Rounded.AccessibilityNew,
                title = "SCREEN READER & SYSTEM ACCESS",
                subtitle = "Required for screen reading, WhatsApp/Facebook auto-actions & brightness"
            )
            GroupedSettingsCard {
                PermissionRowItem(
                    icon = Icons.Rounded.AccessibilityNew,
                    title = "Screen Reader (Accessibility Service)",
                    subtitle = if (summary.accessibilityAllowed) {
                        "Active - Screen OCR, WhatsApp Auto-Send, Facebook Auto-Post & UI taps ready"
                    } else {
                        "Tap to enable MYRA in Accessibility Settings (for screen reading & automation)"
                    },
                    pillText = if (summary.accessibilityAllowed) "Active" else "Open Settings",
                    allowed = summary.accessibilityAllowed,
                    onClick = { openAccessibilitySettings(context) },
                    testTag = "permission_accessibility_row"
                )
                if (!summary.accessibilityAllowed) {
                    SettingsCardDivider()
                    PermissionRowItem(
                        icon = Icons.Rounded.Info,
                        title = "Allow Restricted Settings (Android 13+)",
                        subtitle = "If Accessibility is greyed out, open App Info -> tap 3 dots (⋮) -> Allow restricted settings",
                        pillText = "App Info",
                        allowed = false,
                        onClick = { openAppDetailsSettings(context) },
                        testTag = "permission_restricted_settings_helper_row"
                    )
                }
                SettingsCardDivider()
                PermissionRowItem(
                    icon = Icons.Rounded.WbSunny,
                    title = "Modify System Settings",
                    subtitle = if (summary.writeSettingsAllowed) {
                        "On - ${prefs.assistantName} can adjust system display brightness"
                    } else {
                        "Allows ${prefs.assistantName} to change device screen brightness & display settings"
                    },
                    pillText = if (summary.writeSettingsAllowed) "Allowed" else "Open Settings",
                    allowed = summary.writeSettingsAllowed,
                    onClick = { openWriteSettings(context) },
                    testTag = "permission_write_settings_row"
                )
                SettingsCardDivider()
                PermissionRowItem(
                    icon = Icons.Rounded.BatteryChargingFull,
                    title = "Unrestricted Battery Usage",
                    subtitle = if (summary.batteryUnrestricted) {
                        "Unrestricted - Voice service & screen share stay active in background"
                    } else {
                        "Disable battery optimization so ${prefs.assistantName} voice doesn't sleep"
                    },
                    pillText = if (summary.batteryUnrestricted) "Unrestricted" else "Optimize Off",
                    allowed = summary.batteryUnrestricted,
                    onClick = { openBatterySettings(context) },
                    testTag = "permission_battery_row"
                )
                SettingsCardDivider()
                PermissionRowItem(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "Floating Voice Bubble (Display Over Apps)",
                    subtitle = if (summary.overlayAllowed) {
                        "Allowed - Floating MYRA bubble can appear on top of Facebook, WhatsApp & YouTube"
                    } else {
                        "Allows floating quick-voice bubble over any other app"
                    },
                    pillText = if (summary.overlayAllowed) "Allowed" else "Allow Overlay",
                    allowed = summary.overlayAllowed,
                    onClick = { openOverlaySettings(context) },
                    testTag = "permission_overlay_row"
                )
                SettingsCardDivider()
                PermissionRowItem(
                    icon = Icons.Rounded.Notifications,
                    title = "Smart Notification Reader & Reply",
                    subtitle = if (summary.notifListenerAllowed) {
                        "Active - Reads WhatsApp/SMS messages aloud & sends voice replies"
                    } else {
                        "Allow MYRA Notification Access to read incoming messages & reply hands-free"
                    },
                    pillText = if (summary.notifListenerAllowed) "Active" else "Open Settings",
                    allowed = summary.notifListenerAllowed,
                    onClick = { openNotificationListenerSettings(context) },
                    testTag = "permission_notif_listener_row"
                )
            }

            // 2. VOICE & NOTIFICATIONS Section
            SettingsSectionHeader(
                icon = Icons.Rounded.AutoAwesome,
                title = "VOICE & NOTIFICATIONS",
                subtitle = null
            )
            GroupedSettingsCard {
                PermissionRowItem(
                    icon = Icons.Rounded.Mic,
                    title = "Microphone",
                    subtitle = if (summary.micAllowed) {
                        "On - ${prefs.assistantName} can hear your voice & commands"
                    } else {
                        "Tap to let ${prefs.assistantName} hear your voice"
                    },
                    pillText = when {
                        summary.micAllowed -> "Allowed"
                        Manifest.permission.RECORD_AUDIO in permanentlyDeniedPerms -> "Open Settings"
                        else -> "Allow"
                    },
                    allowed = summary.micAllowed,
                    onClick = {
                        if (summary.micAllowed) {
                            openAppDetailsSettings(context)
                        } else {
                            requestSinglePermission(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    testTag = "permission_mic_row"
                )
                SettingsCardDivider()
                PermissionRowItem(
                    icon = Icons.Rounded.Notifications,
                    title = "Notifications",
                    subtitle = if (summary.notifAllowed) {
                        "On - Reminders, hands-free voice bar & alerts enabled"
                    } else {
                        "Reminders, scheduled tasks and hands-free background status"
                    },
                    pillText = if (summary.notifAllowed) "Allowed" else "Allow",
                    allowed = summary.notifAllowed,
                    onClick = {
                        if (!summary.notifAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            !context.isPermGranted(Manifest.permission.POST_NOTIFICATIONS)
                        ) {
                            requestSinglePermission(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            openNotificationSettings(context)
                        }
                    },
                    testTag = "permission_notifications_row"
                )
            }

            // 3. CALLING & CONTACTS Section
            SettingsSectionHeader(
                icon = Icons.Rounded.Call,
                title = "CALLING AND CONTACTS",
                subtitle = null
            )
            GroupedSettingsCard {
                PermissionRowItem(
                    icon = Icons.Rounded.Contacts,
                    title = "Contacts",
                    subtitle = if (summary.contactsAllowed) {
                        "On - Finds numbers by name for calls & WhatsApp"
                    } else {
                        "Lets ${prefs.assistantName} find a number when you say a name"
                    },
                    pillText = when {
                        summary.contactsAllowed -> "Allowed"
                        Manifest.permission.READ_CONTACTS in permanentlyDeniedPerms -> "Open Settings"
                        else -> "Allow"
                    },
                    allowed = summary.contactsAllowed,
                    onClick = {
                        if (summary.contactsAllowed) {
                            openAppDetailsSettings(context)
                        } else {
                            requestSinglePermission(Manifest.permission.READ_CONTACTS)
                        }
                    },
                    testTag = "permission_contacts_row"
                )
                SettingsCardDivider()
                PermissionRowItem(
                    icon = Icons.Rounded.Call,
                    title = "Phone Calls",
                    subtitle = if (summary.callsAllowed) {
                        "On - ${prefs.assistantName} can place calls directly"
                    } else {
                        "Lets ${prefs.assistantName} place calls directly"
                    },
                    pillText = when {
                        summary.callsAllowed -> "Allowed"
                        Manifest.permission.CALL_PHONE in permanentlyDeniedPerms -> "Open Settings"
                        else -> "Allow"
                    },
                    allowed = summary.callsAllowed,
                    onClick = {
                        if (summary.callsAllowed) {
                            openAppDetailsSettings(context)
                        } else {
                            requestSinglePermission(Manifest.permission.CALL_PHONE)
                        }
                    },
                    testTag = "permission_calls_row"
                )
            }

            // 4. CAMERA & VISION Section
            SettingsSectionHeader(
                icon = Icons.Rounded.RemoveRedEye,
                title = "CAMERA & VISION",
                subtitle = null
            )
            GroupedSettingsCard {
                PermissionRowItem(
                    icon = Icons.Rounded.CameraAlt,
                    title = "Camera",
                    subtitle = if (summary.cameraAllowed) {
                        "On - ${prefs.assistantName} can analyze live camera & scenes"
                    } else {
                        "Lets ${prefs.assistantName} see through your camera"
                    },
                    pillText = when {
                        summary.cameraAllowed -> "Allowed"
                        Manifest.permission.CAMERA in permanentlyDeniedPerms -> "Open Settings"
                        else -> "Allow"
                    },
                    allowed = summary.cameraAllowed,
                    onClick = {
                        if (summary.cameraAllowed) {
                            openAppDetailsSettings(context)
                        } else {
                            requestSinglePermission(Manifest.permission.CAMERA)
                        }
                    },
                    testTag = "permission_camera_row"
                )
            }

            // 5. BLUETOOTH & PC REMOTE CONTROL Section
            SettingsSectionHeader(
                icon = Icons.Rounded.Bluetooth,
                title = "BLUETOOTH & PC REMOTE CONTROL",
                subtitle = null
            )
            GroupedSettingsCard {
                PermissionRowItem(
                    icon = Icons.Rounded.Bluetooth,
                    title = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        "Nearby Devices (Bluetooth & PC Control)"
                    } else {
                        "Bluetooth & Location Discovery"
                    },
                    subtitle = if (summary.bluetoothAllowed) {
                        "On - ${prefs.assistantName} can scan, pair & link phones, speakers, and PCs"
                    } else {
                        "Tap to let ${prefs.assistantName} scan, pair & connect phones, speakers, and PCs via Bluetooth"
                    },
                    pillText = if (summary.bluetoothAllowed) "Allowed" else "Allow",
                    allowed = summary.bluetoothAllowed,
                    onClick = {
                        if (summary.bluetoothAllowed) {
                            openAppDetailsSettings(context)
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            multiPermLauncher.launch(
                                arrayOf(
                                    Manifest.permission.BLUETOOTH_CONNECT,
                                    Manifest.permission.BLUETOOTH_SCAN,
                                    Manifest.permission.BLUETOOTH_ADVERTISE
                                )
                            )
                        } else {
                            requestSinglePermission(Manifest.permission.ACCESS_FINE_LOCATION)
                        }
                    },
                    testTag = "permission_bluetooth_hid_row"
                )
                SettingsCardDivider()
                PermissionRowItem(
                    icon = Icons.Rounded.Settings,
                    title = "System Bluetooth Pairing",
                    subtitle = "Pair your laptop, desktop or wireless headset in Android Settings",
                    pillText = "Bluetooth",
                    allowed = summary.bluetoothAllowed,
                    onClick = { openBluetoothSettings(context) },
                    testTag = "permission_bluetooth_settings_row"
                )
            }

            // 6. ALL SYSTEM PERMISSIONS Section
            SettingsSectionHeader(
                icon = Icons.Rounded.VerifiedUser,
                title = "SYSTEM APP INFO",
                subtitle = null
            )
            GroupedSettingsCard {
                PermissionRowItem(
                    icon = Icons.Rounded.Settings,
                    title = "App Info & All System Permissions",
                    subtitle = "Open Android App Settings to review all permissions or manage blocked toggles",
                    pillText = "Open App Info",
                    allowed = summary.grantedCount == summary.totalCount,
                    onClick = { openAppDetailsSettings(context) },
                    testTag = "permission_app_info_row"
                )
            }

            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun PermissionRowItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    pillText: String,
    allowed: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag(testTag)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PurpleIconBadge(icon = icon, size = 40.dp)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        Surface(
            shape = RoundedCornerShape(50),
            color = if (allowed) ReadyBadgeBg else MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
            border = BorderStroke(
                width = 1.dp,
                color = if (allowed) EmeraldReady.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
            )
        ) {
            Text(
                text = pillText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (allowed) EmeraldReady else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
        Spacer(Modifier.width(6.dp))
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun GitHubAppUpdateScreen(
    viewModel: MyraMainViewModel,
    onBack: () -> Unit,
    bottomBarInset: PaddingValues = PaddingValues(bottom = 96.dp)
) {
    val context = LocalContext.current
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val isChecking by viewModel.isCheckingAppUpdate.collectAsStateWithLifecycle()
    val updateStatus by viewModel.gitHubUpdateStatus.collectAsStateWithLifecycle()
    val updateError by viewModel.gitHubUpdateError.collectAsStateWithLifecycle()

    var repoInput by remember(prefs.githubRepo) { mutableStateOf(prefs.githubRepo) }
    var tokenInput by remember(prefs.githubToken) { mutableStateOf(prefs.githubToken) }
    var showToken by remember { mutableStateOf(false) }

    fun openExternalUrl(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
        }
    }

    val parsedSlug = remember(repoInput) {
        GitHubUpdateService.parseRepoSlug(repoInput)?.let { "${it.first}/${it.second}" }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(bottomBarInset)
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundedBackButton(onClick = onBack, testTag = "github_update_back_button")
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "GitHub App Update",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "সরাসরি GitHub থেকে নতুন ভার্সন চেক ও আপডেট করুন",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Installed Version Summary Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PurpleIconBadge(icon = Icons.Rounded.SystemUpdate, size = 44.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "বর্তমান ইনস্টল করা ভার্সন",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${prefs.assistantName} v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    ReadyBadge(
                        text = if (updateStatus?.hasNewRelease == true) "Update Ready" else "Installed",
                        ready = true
                    )
                }
            }

            // GitHub Repository Configuration Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "GitHub রিপোজিটরি সেটআপ",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "আপনি যে GitHub রিপোজিটরিতে Google AI Studio থেকে কোড Push করবেন, তার লিংক বা username/repo নিচে সেভ করুন।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = repoInput,
                        onValueChange = { repoInput = it },
                        label = { Text("GitHub Repo (e.g. username/myra-app)") },
                        placeholder = { Text("https://github.com/username/myra-app") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("github_repo_input")
                    )

                    if (parsedSlug != null) {
                        Text(
                            text = "✓ Detected repository: github.com/$parsedSlug",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldReady
                        )
                    }

                    OutlinedTextField(
                        value = tokenInput,
                        onValueChange = { tokenInput = it },
                        label = { Text("GitHub Token (Private Repo হলে দিন, নাহলে খালি রাখুন)") },
                        placeholder = { Text("ghp_xxxxxxxxxxxx") },
                        singleLine = true,
                        visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(
                                onClick = { showToken = !showToken },
                                modifier = Modifier.testTag("github_token_visibility_toggle")
                            ) {
                                Icon(
                                    imageVector = if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showToken) "Hide token" else "Show token"
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("github_token_input")
                    )

                    if (isChecking) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                viewModel.saveGitHubConfig(
                                    repo = repoInput,
                                    token = tokenInput,
                                    checkNow = true
                                )
                            },
                            enabled = !isChecking && repoInput.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 50.dp)
                                .testTag("github_check_update_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Check GitHub update",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (isChecking) "চেক হচ্ছে..." else "সেভ ও আপডেট চেক করুন")
                        }
                    }
                }
            }

            if (!updateError.isNullOrBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = updateError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        if (parsedSlug != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { openExternalUrl("https://github.com/$parsedSlug/releases") },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("github_error_open_releases_button"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Releases খুলুন")
                                }
                                OutlinedButton(
                                    onClick = { openExternalUrl("https://github.com/settings/tokens/new?scopes=public_repo&description=MYRA-Updater") },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("github_error_create_token_button"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Token তৈরি করুন")
                                }
                            }
                        }
                    }
                }
            }

            val status = updateStatus
            if (status != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (status.hasNewRelease) EmeraldReady.copy(alpha = 0.55f)
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = when {
                                    status.hasNewRelease -> "নতুন আপডেট পাওয়া গেছে!"
                                    status.isBuildRunning -> "নতুন APK বিল্ড চলছে..."
                                    status.latestTagName == null -> "রিপোজিটরি সংযুক্ত হয়েছে"
                                    else -> "অ্যাপটি সর্বশেষ ভার্সনে আছে"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (status.hasNewRelease) EmeraldReady else MaterialTheme.colorScheme.onSurface
                            )
                            ReadyBadge(
                                text = status.latestTagName ?: status.defaultBranch,
                                ready = status.hasNewRelease || status.latestTagName != null
                            )
                        }

                        if (!status.latestCommitShaShort.isNullOrBlank()) {
                            Text(
                                text = "সর্বশেষ Commit (${status.defaultBranch} • ${status.latestCommitShaShort}): ${status.latestCommitMessage ?: ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (!status.workflowState.isNullOrBlank()) {
                            val buildLabel = when {
                                status.isBuildRunning -> "GitHub Actions: বিল্ড হচ্ছে (${status.workflowState}) — ১-২ মিনিট পর আবার চেক করুন"
                                !status.workflowConclusion.isNullOrBlank() ->
                                    "GitHub Actions বিল্ড: ${status.workflowState} (${status.workflowConclusion})"
                                else -> "GitHub Actions: ${status.workflowState}"
                            }
                            Text(
                                text = buildLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (status.isBuildRunning) NeonCyanAccent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (!status.apkAssetName.isNullOrBlank()) {
                            val sizeMb = status.apkAssetSizeBytes?.let {
                                String.format(Locale.US, "%.1f MB", it / (1024.0 * 1024.0))
                            }
                            Text(
                                text = "রিলিজ ফাইল: ${status.apkAssetName}${if (sizeMb != null) " ($sizeMb)" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        } else if (status.latestTagName == null) {
                            Text(
                                text = "এই রিপোজিটরিতে এখনো কোনো GitHub Release APK তৈরি হয়নি। Google AI Studio থেকে এই কোড Push করলেই অটোমেটিক APK Release তৈরি হয়ে যাবে।",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (!status.releaseNotes.isNullOrBlank()) {
                            Text(
                                text = status.releaseNotes.take(260),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (status.apkDownloadUrl != null || status.releaseHtmlUrl != null) {
                            Button(
                                onClick = { openExternalUrl(status.bestInstallOrBrowseUrl) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("github_download_apk_button"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (status.hasNewRelease) EmeraldReady else MaterialTheme.colorScheme.primary
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudDownload,
                                    contentDescription = "Download update APK",
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (status.apkDownloadUrl != null) {
                                        if (status.hasNewRelease) {
                                            "আপডেট APK ডাউনলোড ও ইনস্টল করুন (${status.latestTagName})"
                                        } else {
                                            "সর্বশেষ APK ডাউনলোড করুন (${status.latestTagName ?: "APK"})"
                                        }
                                    } else {
                                        "GitHub Release পেজ খুলুন"
                                    },
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    openExternalUrl(status.releaseHtmlUrl ?: "https://github.com/${status.repoSlug}/releases")
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("github_open_releases_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = "Open GitHub Releases",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Releases")
                            }
                            OutlinedButton(
                                onClick = {
                                    openExternalUrl(status.actionsHtmlUrl ?: "https://github.com/${status.repoSlug}/actions")
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("github_open_actions_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = "Open GitHub Actions",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Actions Build")
                            }
                        }
                    }
                }
            }

            // Step-by-step Guide Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "অটো-আপডেট কিভাবে কাজ করবে?",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "১. Google AI Studio থেকে নতুন পরিবর্তন GitHub-এ Push করুন (এই প্রজেক্টে অটো APK বিল্ড ওয়ার্কফ্লো যুক্ত করা আছে)।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "২. Push করার ২-৩ মিনিটের মধ্যে GitHub Actions নতুন APK তৈরি করে Release হিসেবে প্রকাশ করবে (একই সাইনিং কী থাকায় পুরনো ডেটা মুছবে না)।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "৩. এই পেজ থেকে 'সেভ ও আপডেট চেক করুন' ও 'আপডেট APK ডাউনলোড ও ইনস্টল করুন' বাটনে চাপলেই ফোনে নতুন ভার্সন আপডেট হয়ে যাবে।",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
        }
    }
}



