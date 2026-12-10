package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.UiState
import com.example.data.model.WorkspaceFile
import com.example.ui.components.GlassCard
import com.example.viewmodel.ControlAutomationViewModel

@Composable
fun AutomationWorkflowsTab(
    viewModel: ControlAutomationViewModel,
    onOpenBtRemote: () -> Unit = {}
) {
    val workflowsState by viewModel.workflowsState.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()

    var wfName by remember { mutableStateOf("") }
    var wfActionType by remember { mutableStateOf("ai_briefing") }
    var wfActionParam by remember { mutableStateOf("") }
    var wfTriggerType by remember { mutableStateOf("manual") }
    var wfScheduleTime by remember { mutableStateOf("08:00") }
    var appSearchQuery by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FloatingBubbleAndWidgetCard(viewModel = viewModel)

        SmartComboScenesCard(viewModel = viewModel)

        LaptopMacroWorkflowSection(
            viewModel = viewModel,
            onOpenBtRemote = onOpenBtRemote
        )

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text("Phone Automation Workflow", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Automate phone apps, AI briefings, volume, web search & WhatsApp.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = wfName,
                onValueChange = { wfName = it },
                label = { Text("Workflow Name (optional)") },
                placeholder = { Text("e.g., Morning Briefing or Open Spotify") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("workflow_name_input")
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "ai_briefing" to "AI Briefing",
                    "open_app" to "Open App",
                    "close_app" to "Close App",
                    "youtube_play" to "YouTube Play",
                    "set_volume" to "Set Volume",
                    "web_search" to "Web Search",
                    "whatsapp_draft" to "WhatsApp Draft"
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = wfActionType == key,
                        onClick = { wfActionType = key },
                        label = { Text(label) }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("manual" to "Manual", "voice" to "Voice Trigger", "scheduled" to "Scheduled").forEach { (k, l) ->
                    FilterChip(
                        selected = wfTriggerType == k,
                        onClick = { wfTriggerType = k },
                        label = { Text(l) }
                    )
                }
            }
            if (wfTriggerType == "scheduled") {
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = wfScheduleTime,
                    onValueChange = { wfScheduleTime = it },
                    label = { Text("Schedule Time (HH:mm)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = wfActionParam,
                onValueChange = { wfActionParam = it },
                label = { Text("Action Parameter (app name, %, query, or topic)") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    viewModel.createWorkflow(
                        name = wfName,
                        triggerType = wfTriggerType,
                        voicePhrase = wfName.lowercase(),
                        scheduleTime = if (wfTriggerType == "scheduled") wfScheduleTime else "",
                        actionType = wfActionType,
                        actionParam = wfActionParam
                    )
                    wfName = ""
                    wfActionParam = ""
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("save_workflow_button")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Save Workflow")
            }
        }

        when (val state = workflowsState) {
            is UiState.Loading -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            is UiState.Error -> Text(state.message, color = MaterialTheme.colorScheme.error)
            is UiState.Success -> {
                Text("Saved Workflows (${state.data.size})", style = MaterialTheme.typography.titleMedium)
                state.data.forEach { wf ->
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(wf.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${wf.actionType} • ${wf.triggerType} ${wf.scheduleTime} • Runs: ${wf.runCount}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = wf.enabled,
                                onCheckedChange = { viewModel.toggleWorkflow(wf) }
                            )
                            IconButton(onClick = { viewModel.executeWorkflow(wf) }) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Execute workflow")
                            }
                            IconButton(onClick = { viewModel.deleteWorkflow(wf.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete workflow")
                            }
                        }
                    }
                }
            }
        }

        // Installed App Launcher
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text("Application Launcher (${installedApps.size})", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = appSearchQuery,
                onValueChange = { appSearchQuery = it },
                label = { Text("Filter installed apps") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            val filtered = installedApps.filter {
                appSearchQuery.isBlank() || it.label.contains(appSearchQuery, ignoreCase = true)
            }.take(18)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                filtered.forEach { app ->
                    AssistChip(
                        onClick = { viewModel.launchApp(app.packageName) },
                        label = { Text(app.label) },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                        }
                    )
                }
            }
            if (appSearchQuery.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { viewModel.closeApp(appSearchQuery) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Close / Minimize '$appSearchQuery'")
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun FileManagerTab(viewModel: ControlAutomationViewModel) {
    val context = LocalContext.current
    val currentFolder by viewModel.currentFolder.collectAsStateWithLifecycle()
    val files by viewModel.workspaceFiles.collectAsStateWithLifecycle()
    val fileAnalysis by viewModel.fileAnalysis.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var showCreateFileDialog by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<WorkspaceFile?>(null) }
    var moveTarget by remember { mutableStateOf<WorkspaceFile?>(null) }
    var previewTarget by remember { mutableStateOf<Pair<String, String>?>(null) }

    val importDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            val content = context.contentResolver.openInputStream(it)?.bufferedReader()?.use { r -> r.readText() }
                .orEmpty()
            if (content.isNotBlank()) {
                val name = "imported_${System.currentTimeMillis()}.txt"
                viewModel.createFile(name, content)
            }
        }
    }

    if (showCreateFileDialog) {
        var name by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateFileDialog = false },
            title = { Text("Create Workspace File") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("File name (e.g. notes.md)") })
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Content") }, minLines = 3)
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.createFile(name, body)
                    showCreateFileDialog = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFileDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showCreateFolderDialog) {
        var folderName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            title = { Text("New Folder") },
            text = {
                OutlinedTextField(value = folderName, onValueChange = { folderName = it }, label = { Text("Folder name") })
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.createFolder(folderName)
                    showCreateFolderDialog = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFolderDialog = false }) { Text("Cancel") }
            }
        )
    }

    renameTarget?.let { target ->
        var newName by remember { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename ${target.name}") },
            text = {
                OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text("New name") })
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.renameFile(target.relativePath, newName)
                    renameTarget = null
                }) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    previewTarget?.let { (fileName, fileBody) ->
        AlertDialog(
            onDismissRequest = { previewTarget = null },
            title = { Text(fileName) },
            text = {
                Text(fileBody.take(3000), style = MaterialTheme.typography.bodySmall)
            },
            confirmButton = {
                Button(onClick = { previewTarget = null }) { Text("Close") }
            }
        )
    }

    moveTarget?.let { target ->
        val folders = remember(moveTarget) { viewModel.listWorkspaceFolders() }
        AlertDialog(
            onDismissRequest = { moveTarget = null },
            title = { Text("Move '${target.name}' to Folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    folders.forEach { folderRel ->
                        OutlinedButton(
                            onClick = {
                                viewModel.moveFile(target.relativePath, folderRel)
                                moveTarget = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Folder, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(folderRel.ifBlank { "Workspace / root" })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { moveTarget = null }) { Text("Cancel") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (currentFolder.isNotBlank()) {
                IconButton(onClick = { viewModel.navigateUpFolder() }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Up folder")
                }
            }
            Text(
                text = "Workspace / ${currentFolder.ifBlank { "root" }}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { showCreateFolderDialog = true }) {
                Icon(Icons.Rounded.CreateNewFolder, contentDescription = "Create folder")
            }
            IconButton(onClick = { showCreateFileDialog = true }) {
                Icon(Icons.Rounded.Add, contentDescription = "Create file")
            }
            IconButton(onClick = { importDocumentLauncher.launch(arrayOf("text/*", "application/json")) }) {
                Icon(Icons.Rounded.UploadFile, contentDescription = "Import file")
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = {
                searchQuery = it
                viewModel.searchFiles(it)
            },
            label = { Text("Smart File Search") },
            modifier = Modifier.fillMaxWidth()
        )

        when (val fa = fileAnalysis) {
            is UiState.Loading -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            is UiState.Error -> Text(fa.message, color = MaterialTheme.colorScheme.error)
            is UiState.Success -> GlassCard(
                modifier = Modifier.fillMaxWidth(),
                accentColor = MaterialTheme.colorScheme.secondary
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("AI File Analysis", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { viewModel.dismissFileAnalysis() }) { Text("Dismiss") }
                }
                Text(fa.data, style = MaterialTheme.typography.bodySmall)
            }
            null -> Unit
        }

        files.forEach { file ->
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (file.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                        contentDescription = null,
                        tint = if (file.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(file.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (file.isDirectory) "Folder" else "${file.sizeBytes} bytes",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (file.isDirectory) {
                        TextButton(onClick = { viewModel.openFolder(file.relativePath) }) { Text("Open") }
                    } else {
                        IconButton(onClick = {
                            previewTarget = file.name to viewModel.readFileText(file.relativePath)
                        }) {
                            Icon(Icons.Rounded.Description, contentDescription = "View file")
                        }
                        IconButton(onClick = { viewModel.analyzeWorkspaceFile(file) }) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = "AI analyze file")
                        }
                    }
                    IconButton(onClick = { moveTarget = file }) {
                        Icon(Icons.Rounded.DriveFileMove, contentDescription = "Move")
                    }
                    IconButton(onClick = { renameTarget = file }) {
                        Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = "Rename")
                    }
                    IconButton(onClick = { viewModel.deleteFile(file.relativePath) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete")
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun CommunicationTab(viewModel: ControlAutomationViewModel) {
    val context = LocalContext.current
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val smartReplies by viewModel.smartReplies.collectAsStateWithLifecycle()

    var phoneInput by remember { mutableStateOf("") }
    var messageBody by remember { mutableStateOf("") }
    var incomingMessage by remember { mutableStateOf("") }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.loadContacts()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SmartNotificationReaderCard(viewModel = viewModel)

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text("WhatsApp & Message Automation", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = phoneInput,
                onValueChange = { phoneInput = it },
                label = { Text("Phone Number (optional, with country code)") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = messageBody,
                onValueChange = { messageBody = it },
                label = { Text("Message Text") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { viewModel.sendWhatsApp(phoneInput, messageBody) },
                enabled = messageBody.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("send_whatsapp_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Send via WhatsApp")
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text("AI Smart Replies", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = incomingMessage,
                onValueChange = { incomingMessage = it },
                label = { Text("Paste incoming message") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { viewModel.generateSmartReplies(incomingMessage, "WhatsApp reply") },
                enabled = incomingMessage.isNotBlank()
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Generate Smart Replies")
            }
            Spacer(Modifier.height(8.dp))
            when (val sr = smartReplies) {
                is UiState.Loading -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                is UiState.Error -> Text(sr.message, color = MaterialTheme.colorScheme.error)
                is UiState.Success -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "Casual" to sr.data.casual,
                            "Professional" to sr.data.professional,
                            "Concise" to sr.data.concise
                        ).forEach { (tone, reply) ->
                            OutlinedButton(
                                onClick = { messageBody = reply },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("$tone: $reply", maxLines = 2)
                            }
                        }
                    }
                }
                null -> Unit
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Device Contacts (${contacts.size})", style = MaterialTheme.typography.titleMedium)
                Button(onClick = {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.READ_CONTACTS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) viewModel.loadContacts()
                    else contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                }) {
                    Text("Sync Contacts")
                }
            }
            Spacer(Modifier.height(8.dp))
            contacts.take(15).forEach { contact ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(contact.name, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            contact.phoneNumber,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { phoneInput = contact.phoneNumber }) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Use in WhatsApp")
                    }
                    IconButton(onClick = { viewModel.dialContact(contact.phoneNumber) }) {
                        Icon(Icons.Rounded.Call, contentDescription = "Dial contact")
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
