package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AiEngine
import com.example.data.model.ChatMessage
import com.example.data.model.UiState
import com.example.service.SUPPORTED_VOICE_LANGUAGES
import com.example.service.VoiceStatus
import com.example.ui.components.GlassCard
import com.example.ui.components.MyraNeuralOrbWaveform
import com.example.ui.components.PurpleIconBadge
import com.example.ui.components.StatusPill
import com.example.ui.theme.IconBadgePurple
import com.example.ui.theme.VibrantViolet
import com.example.viewmodel.ControlAutomationViewModel
import com.example.viewmodel.MyraMainViewModel
import com.example.viewmodel.StudioResearchViewModel

@Composable
fun ChatScreen(
    viewModel: MyraMainViewModel,
    bottomBarInset: PaddingValues = PaddingValues(bottom = 90.dp)
) {
    val context = LocalContext.current
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val voiceStatus by viewModel.voiceStatus.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.partialTranscript.collectAsStateWithLifecycle()
    val rmsLevel by viewModel.rmsLevel.collectAsStateWithLifecycle()
    val voiceError by viewModel.voiceError.collectAsStateWithLifecycle()
    val isGenerating by viewModel.isGenerating.collectAsStateWithLifecycle()
    val streamingReply by viewModel.streamingReply.collectAsStateWithLifecycle()
    val deepResearch by viewModel.deepResearchMode.collectAsStateWithLifecycle()
    val actionBanner by viewModel.actionBanner.collectAsStateWithLifecycle()
    val errorBanner by viewModel.errorBanner.collectAsStateWithLifecycle()

    var inputText by remember { mutableStateOf("") }
    var engineMenuOpen by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.toggleVoiceListening()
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

    val messages = (messagesState as? UiState.Success)?.data.orEmpty()
    LaunchedEffect(messages.size, streamingReply) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(bottomBarInset)
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "${prefs.assistantName} Chat",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = if (isOnline) {
                        "${prefs.selectedEngine.displayName} • ${prefs.activePersonality.title} • JSON Active"
                    } else {
                        "Offline JSON Mode • ${prefs.activePersonality.title}"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    AssistChip(
                        onClick = { engineMenuOpen = true },
                        label = { Text(prefs.selectedEngine.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.testTag("chat_engine_chip")
                    )
                    DropdownMenu(
                        expanded = engineMenuOpen,
                        onDismissRequest = { engineMenuOpen = false }
                    ) {
                        AiEngine.entries.forEach { eng ->
                            DropdownMenuItem(
                                text = { Text(eng.displayName) },
                                onClick = {
                                    viewModel.selectEngine(eng)
                                    engineMenuOpen = false
                                }
                            )
                        }
                    }
                }
                IconButton(
                    onClick = { viewModel.clearChatHistory() },
                    modifier = Modifier.testTag("clear_chat_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = "Clear conversation",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (voiceStatus != VoiceStatus.IDLE || isGenerating) {
            MyraNeuralOrbWaveform(
                voiceStatus = voiceStatus,
                rmsLevel = rmsLevel,
                isGenerating = isGenerating
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = deepResearch,
                onClick = { viewModel.toggleDeepResearch() },
                label = { Text("Deep Research") },
                leadingIcon = { Icon(Icons.Rounded.Psychology, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("deep_research_chip")
            )
            FilterChip(
                selected = prefs.wakeWordEnabled,
                onClick = { viewModel.setWakeWord(!prefs.wakeWordEnabled) },
                label = { Text("Hey MYRA Wake") },
                leadingIcon = { Icon(Icons.Rounded.Hearing, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("wake_word_chip")
            )
            FilterChip(
                selected = prefs.autoSpeakReplies,
                onClick = { viewModel.setAutoSpeak(!prefs.autoSpeakReplies) },
                label = { Text("Auto-Speak") },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("auto_speak_chip")
            )
        }

        if (partialTranscript.isNotBlank()) {
            StatusPill(
                label = "Listening: \"$partialTranscript\"",
                active = true,
                icon = Icons.Rounded.Mic,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        if (!actionBanner.isNullOrBlank()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .clickable { viewModel.dismissBanner() },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f))
            ) {
                Text(
                    text = actionBanner.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        val visibleError = errorBanner ?: voiceError
        if (!visibleError.isNullOrBlank()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .clickable { viewModel.dismissBanner() },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
            ) {
                Text(
                    text = visibleError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        if (isGenerating) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 8.dp)
        ) {
            when (val state = messagesState) {
                is UiState.Loading -> {
                    Text(
                        text = "Loading cloud conversations...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
                is UiState.Error -> {
                    GlassCard(
                        modifier = Modifier.align(Alignment.Center),
                        accentColor = MaterialTheme.colorScheme.error
                    ) {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                is UiState.Success -> {
                    if (state.data.isEmpty() && streamingReply.isBlank()) {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = VibrantViolet,
                                modifier = Modifier.size(34.dp)
                            )
                            Text(
                                text = "Ask ${prefs.assistantName} anything or issue an Android command.",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    "Set volume to 65%",
                                    "Remember my workspace is Kotlin",
                                    "Research quantum AI breakthroughs",
                                    "Draft a WhatsApp check-in"
                                ).forEach { suggestion ->
                                    AssistChip(
                                        onClick = { viewModel.sendPrompt(suggestion) },
                                        label = { Text(suggestion, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    )
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(state.data, key = { it.id }) { msg ->
                                ChatMessageBubble(
                                    assistantName = prefs.assistantName,
                                    message = msg,
                                    onSpeak = { viewModel.speakText(msg.content) }
                                )
                            }
                            if (streamingReply.isNotBlank()) {
                                item(key = "streaming_bubble") {
                                    ChatMessageBubble(
                                        assistantName = prefs.assistantName,
                                        message = ChatMessage(
                                            id = "streaming",
                                            role = "assistant",
                                            content = streamingReply,
                                            mode = if (deepResearch) "research" else "chat",
                                            modelUsed = prefs.selectedEngine.id
                                        ),
                                        onSpeak = {}
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledIconButton(
                onClick = { requestMicAndListen() },
                modifier = Modifier
                    .size(50.dp)
                    .testTag("chat_mic_button"),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (voiceStatus == VoiceStatus.LISTENING || voiceStatus == VoiceStatus.SPEAKING) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                )
            ) {
                Icon(
                    imageVector = if (voiceStatus == VoiceStatus.LISTENING || voiceStatus == VoiceStatus.SPEAKING) {
                        Icons.Rounded.Stop
                    } else {
                        Icons.Rounded.Mic
                    },
                    contentDescription = if (voiceStatus == VoiceStatus.LISTENING) "Stop listening" else "Start voice input"
                )
            }

            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Ask me anything...") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("chat_input_field"),
                maxLines = 3,
                shape = RoundedCornerShape(26.dp)
            )

            FilledIconButton(
                onClick = {
                    val text = inputText
                    inputText = ""
                    viewModel.sendPrompt(text)
                },
                enabled = inputText.isNotBlank() && !isGenerating,
                modifier = Modifier
                    .size(50.dp)
                    .testTag("send_chat_button"),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = IconBadgePurple)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Send,
                    contentDescription = "Send message",
                    tint = androidx.compose.ui.graphics.Color.White
                )
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(
    assistantName: String,
    message: ChatMessage,
    onSpeak: () -> Unit
) {
    val isUser = message.role == "user"
    val align = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
    val containerColor = if (isUser) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
    }
    val borderColor = if (isUser) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
    }

    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = align) {
        Surface(
            modifier = Modifier.widthIn(max = 520.dp),
            shape = RoundedCornerShape(18.dp),
            color = containerColor,
            border = BorderStroke(1.dp, borderColor)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isUser) "YOU" else "$assistantName • ${message.modelUsed}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                    )
                    if (!isUser) {
                        IconButton(
                            onClick = onSpeak,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = "Read aloud",
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryAndMemoryScreen(
    viewModel: MyraMainViewModel,
    controlViewModel: ControlAutomationViewModel,
    studioViewModel: StudioResearchViewModel,
    onOpenPersonalJson: () -> Unit,
    onOpenControl: () -> Unit,
    onOpenStudio: () -> Unit,
    bottomBarInset: PaddingValues = PaddingValues(bottom = 96.dp)
) {
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val memoriesState by viewModel.memoriesState.collectAsStateWithLifecycle()
    val workflowsState by controlViewModel.workflowsState.collectAsStateWithLifecycle()
    val webProjectsState by studioViewModel.savedWebsitesState.collectAsStateWithLifecycle()
    val personalProfile by viewModel.personalProfile.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var memoryTitle by remember { mutableStateOf("") }
    var memoryContent by remember { mutableStateOf("") }
    var memoryCategory by remember { mutableStateOf("fact") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(bottomBarInset)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        Text(
            text = "History & AI Memory",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = "Conversations, long-term AI memories, saved workflows & web builds",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))

        PrimaryTabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Chats & Projects") }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Memory Vault") }
            )
        }

        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            label = { Text(if (selectedTab == 0) "Search chat history" else "Search AI memories") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        )

        Spacer(Modifier.height(10.dp))

        val filteredMessages = remember(messagesState, searchQuery) {
            (messagesState as? UiState.Success)?.data
                ?.filter { searchQuery.isBlank() || it.content.contains(searchQuery, ignoreCase = true) }
                ?.reversed()
                .orEmpty()
        }
        val filteredMemories = remember(memoriesState, searchQuery) {
            (memoriesState as? UiState.Success)?.data
                ?.filter {
                    searchQuery.isBlank() ||
                        it.title.contains(searchQuery, ignoreCase = true) ||
                        it.content.contains(searchQuery, ignoreCase = true)
                }
                .orEmpty()
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 12.dp)
        ) {
            if (selectedTab == 0) {
                item(key = "history_summary_cards") {
                    val workflowCount = (workflowsState as? UiState.Success)?.data?.size ?: 0
                    val webCount = (webProjectsState as? UiState.Success)?.data?.size ?: 0

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            onClick = onOpenPersonalJson,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PurpleIconBadge(Icons.Rounded.DataObject, size = 38.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Personal Profile & Routines (JSON)", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = if (personalProfile.hasAnyData()) {
                                            "Saved on device • DOB, routines, food, medicine & likes"
                                        } else {
                                            "Tap to add your birthday, daily routines, food & medicine"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                onClick = onOpenControl,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    PurpleIconBadge(Icons.Rounded.Bolt, size = 36.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text("$workflowCount Workflows", style = MaterialTheme.typography.titleSmall)
                                        Text("Automation", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }

                            Surface(
                                onClick = onOpenStudio,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    PurpleIconBadge(Icons.Rounded.Public, size = 36.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text("$webCount Websites", style = MaterialTheme.typography.titleSmall)
                                        Text("Web Studio", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }

                when (val ms = messagesState) {
                    is UiState.Loading -> item(key = "history_loading") {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    is UiState.Error -> item(key = "history_error") {
                        Text(ms.message, color = MaterialTheme.colorScheme.error)
                    }
                    is UiState.Success -> {
                        if (filteredMessages.isEmpty()) {
                            item(key = "history_empty") {
                                GlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Text("No chat history yet. Start speaking or typing on Home or Chat!", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        } else {
                            items(filteredMessages, key = { it.id }) { msg ->
                                GlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${msg.role.uppercase()} • ${msg.modelUsed}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = VibrantViolet
                                        )
                                        Text(
                                            text = msg.mode,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = msg.content,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // Memory Vault Tab
                item(key = "memory_add_card") {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text("Add Long-Term AI Memory", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = memoryTitle,
                            onValueChange = { memoryTitle = it },
                            label = { Text("Memory Title") },
                            placeholder = { Text("e.g., Primary Tech Stack") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("memory_title_input")
                        )
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = memoryContent,
                            onValueChange = { memoryContent = it },
                            label = { Text("Details MYRA should always remember") },
                            minLines = 2,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("memory_content_input")
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf("fact", "preference", "project", "contact", "routine").forEach { cat ->
                                FilterChip(
                                    selected = memoryCategory == cat,
                                    onClick = { memoryCategory = cat },
                                    label = { Text(cat.replaceFirstChar { it.uppercase() }) }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                viewModel.addMemory(memoryTitle, memoryContent, memoryCategory)
                                memoryTitle = ""
                                memoryContent = ""
                            },
                            enabled = memoryTitle.isNotBlank() && memoryContent.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("save_memory_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Save to AI Memory Vault")
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { viewModel.loadBuiltInSampleMemories() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("vault_load_sample_memories_btn")
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Load Built-in Sample Memories")
                        }
                    }
                }

                when (val ms = memoriesState) {
                    is UiState.Loading -> item(key = "memory_loading") {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    is UiState.Error -> item(key = "memory_error") {
                        Text(ms.message, color = MaterialTheme.colorScheme.error)
                    }
                    is UiState.Success -> {
                        item(key = "memory_count_header") {
                            Text("Stored Memories (${filteredMemories.size})", style = MaterialTheme.typography.titleMedium)
                        }
                        items(filteredMemories, key = { it.id }) { memory ->
                            GlassCard(
                                modifier = Modifier.fillMaxWidth(),
                                accentColor = if (memory.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "${memory.title} • ${memory.category}",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Text(
                                            memory.content,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { viewModel.toggleMemoryPinned(memory) }) {
                                        Icon(
                                            Icons.Rounded.PushPin,
                                            contentDescription = "Pin memory",
                                            tint = if (memory.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { viewModel.deleteMemory(memory.id) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete memory")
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
