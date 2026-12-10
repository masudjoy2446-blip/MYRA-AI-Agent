package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Cake
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.PersonalProfileJson
import com.example.ui.components.PurpleIconBadge
import com.example.ui.components.ReadyBadge
import com.example.ui.components.RoundedBackButton
import com.example.ui.theme.VibrantViolet
import com.example.viewmodel.MyraMainViewModel

@Composable
fun PersonalDataJsonScreen(
    viewModel: MyraMainViewModel,
    onBack: () -> Unit,
    bottomBarInset: PaddingValues = PaddingValues(bottom = 96.dp)
) {
    val context = LocalContext.current
    val savedProfile by viewModel.personalProfile.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val actionBanner by viewModel.actionBanner.collectAsStateWithLifecycle()
    val errorBanner by viewModel.errorBanner.collectAsStateWithLifecycle()

    var fullName by remember(savedProfile) { mutableStateOf(savedProfile.fullName) }
    var nickname by remember(savedProfile) { mutableStateOf(savedProfile.nickname) }
    var dateOfBirth by remember(savedProfile) { mutableStateOf(savedProfile.dateOfBirth) }
    var morningRoutine by remember(savedProfile) { mutableStateOf(savedProfile.morningRoutine) }
    var afternoonRoutine by remember(savedProfile) { mutableStateOf(savedProfile.afternoonRoutine) }
    var nightRoutine by remember(savedProfile) { mutableStateOf(savedProfile.nightRoutine) }
    var foodRoutine by remember(savedProfile) { mutableStateOf(savedProfile.foodRoutine) }
    var medicineRoutine by remember(savedProfile) { mutableStateOf(savedProfile.medicineRoutine) }
    var likes by remember(savedProfile) { mutableStateOf(savedProfile.likes) }
    var dislikes by remember(savedProfile) { mutableStateOf(savedProfile.dislikes) }
    var extraNotes by remember(savedProfile) { mutableStateOf(savedProfile.extraNotes) }

    var showRawJsonDialog by remember { mutableStateOf(false) }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val jsonText = viewModel.exportFullJsonString()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(jsonText.toByteArray(Charsets.UTF_8))
                }
            } catch (_: Exception) {
            }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val raw = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader()
                    ?.use { it.readText() }
                    .orEmpty()
                if (raw.isNotBlank()) {
                    viewModel.importFullJsonString(raw)
                }
            } catch (_: Exception) {
            }
        }
    }

    fun saveAll() {
        viewModel.savePersonalProfile(
            PersonalProfileJson(
                fullName = fullName.trim(),
                nickname = nickname.trim(),
                dateOfBirth = dateOfBirth.trim(),
                morningRoutine = morningRoutine.trim(),
                afternoonRoutine = afternoonRoutine.trim(),
                nightRoutine = nightRoutine.trim(),
                foodRoutine = foodRoutine.trim(),
                medicineRoutine = medicineRoutine.trim(),
                likes = likes.trim(),
                dislikes = dislikes.trim(),
                extraNotes = extraNotes.trim()
            )
        )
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
                RoundedBackButton(onClick = onBack, testTag = "personal_json_back_button")
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Personal Data & JSON",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "On-device JSON profile for Online & Offline AI",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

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

            // Local JSON Vault Status Card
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
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PurpleIconBadge(icon = Icons.Rounded.DataObject, size = 38.dp)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Local JSON Storage",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (isOnline) "Online + Offline JSON Synced" else "Offline JSON Mode Active",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        ReadyBadge(
                            text = if (savedProfile.hasAnyData()) "Saved" else "Ready",
                            ready = true
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "MYRA automatically reads this JSON file before every reply—both online and offline—so you never have to repeat your birthday, routines, food, medicine, or preferences.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Force Offline JSON Mode",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Answer purely from local JSON without internet",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = prefs.forceOfflineMode,
                            onCheckedChange = { viewModel.setForceOfflineMode(it) },
                            modifier = Modifier.testTag("personal_json_offline_switch")
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showRawJsonDialog = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("View JSON", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { exportJsonLauncher.launch("myra_personal_backup.json") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Export", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { importJsonLauncher.launch(arrayOf("application/json", "*/*")) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Import", maxLines = 1)
                        }
                    }
                }
            }

            // Identity & Date of Birth
            JsonSectionTitle(icon = Icons.Rounded.AutoAwesome, title = "IDENTITY & BIRTHDAY")
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ProfileJsonField(
                        icon = Icons.Rounded.Person,
                        label = "Full Name (আপনার নাম)",
                        value = fullName,
                        placeholder = "e.g., Masud Joy",
                        onValueChange = { fullName = it },
                        testTag = "json_fullname_input"
                    )
                    ProfileJsonField(
                        icon = Icons.Rounded.Person,
                        label = "Nickname (যে নামে ডাকবে)",
                        value = nickname,
                        placeholder = "e.g., Boss / Joy",
                        onValueChange = { nickname = it },
                        testTag = "json_nickname_input"
                    )
                    ProfileJsonField(
                        icon = Icons.Rounded.Cake,
                        label = "Date of Birth (জন্ম তারিখ)",
                        value = dateOfBirth,
                        placeholder = "e.g., 15 May 1999",
                        onValueChange = { dateOfBirth = it },
                        testTag = "json_dob_input"
                    )
                }
            }

            // Daily Routines (Morning, Afternoon, Night)
            JsonSectionTitle(icon = Icons.Rounded.AutoAwesome, title = "DAILY ROUTINES (দৈনিক রুটিন)")
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ProfileJsonField(
                        icon = Icons.Rounded.WbSunny,
                        label = "Morning Routine (সকালের রুটিন)",
                        value = morningRoutine,
                        placeholder = "e.g., Wake at 6:30 AM, walk 30m, breakfast at 8:00 AM...",
                        onValueChange = { morningRoutine = it },
                        minLines = 2,
                        testTag = "json_morning_input"
                    )
                    ProfileJsonField(
                        icon = Icons.Rounded.WbTwilight,
                        label = "Afternoon Routine (দুপুরের রুটিন)",
                        value = afternoonRoutine,
                        placeholder = "e.g., Lunch at 1:30 PM, short rest, coding work...",
                        onValueChange = { afternoonRoutine = it },
                        minLines = 2,
                        testTag = "json_afternoon_input"
                    )
                    ProfileJsonField(
                        icon = Icons.Rounded.Bedtime,
                        label = "Night Routine (রাতের রুটিন)",
                        value = nightRoutine,
                        placeholder = "e.g., Dinner at 9:00 PM, reading, sleep at 11:30 PM...",
                        onValueChange = { nightRoutine = it },
                        minLines = 2,
                        testTag = "json_night_input"
                    )
                }
            }

            // Food & Medicine Routines
            JsonSectionTitle(icon = Icons.Rounded.AutoAwesome, title = "FOOD & MEDICINE (খাবার ও ওষুধ)")
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ProfileJsonField(
                        icon = Icons.Rounded.Restaurant,
                        label = "Food Routine (খাবারের রুটিন)",
                        value = foodRoutine,
                        placeholder = "e.g., Light breakfast, rice & fish for lunch, low-sugar dinner...",
                        onValueChange = { foodRoutine = it },
                        minLines = 2,
                        testTag = "json_food_input"
                    )
                    ProfileJsonField(
                        icon = Icons.Rounded.Medication,
                        label = "Medicine Routine (ওষুধের রুটিন)",
                        value = medicineRoutine,
                        placeholder = "e.g., Vitamin D after breakfast, allergy tablet at 10 PM...",
                        onValueChange = { medicineRoutine = it },
                        minLines = 2,
                        testTag = "json_medicine_input"
                    )
                }
            }

            // Likes, Dislikes & Extra Notes
            JsonSectionTitle(icon = Icons.Rounded.AutoAwesome, title = "PREFERENCES (পছন্দ ও অপছন্দ)")
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ProfileJsonField(
                        icon = Icons.Rounded.Favorite,
                        label = "Likes (পছন্দ)",
                        value = likes,
                        placeholder = "e.g., Black coffee, biryani, cricket, coding, calm music...",
                        onValueChange = { likes = it },
                        minLines = 2,
                        testTag = "json_likes_input"
                    )
                    ProfileJsonField(
                        icon = Icons.Rounded.ThumbDown,
                        label = "Dislikes (অপছন্দ)",
                        value = dislikes,
                        placeholder = "e.g., Too spicy food, loud noise, waking up late...",
                        onValueChange = { dislikes = it },
                        minLines = 2,
                        testTag = "json_dislikes_input"
                    )
                    ProfileJsonField(
                        icon = Icons.Rounded.Notes,
                        label = "Extra Notes (অন্যান্য জরুরি তথ্য)",
                        value = extraNotes,
                        placeholder = "e.g., Allergies, emergency contacts, goals...",
                        onValueChange = { extraNotes = it },
                        minLines = 2,
                        testTag = "json_notes_input"
                    )
                }
            }

            Button(
                onClick = { saveAll() },
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = VibrantViolet),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("save_personal_json_button")
            ) {
                Icon(Icons.Rounded.Save, contentDescription = null, tint = Color.White)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Save Personal Data to JSON",
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
            Spacer(Modifier.height(14.dp))
        }
    }

    if (showRawJsonDialog) {
        val rawJson = remember(savedProfile, showRawJsonDialog) { viewModel.exportFullJsonString() }
        AlertDialog(
            onDismissRequest = { showRawJsonDialog = false },
            title = { Text("Device JSON File Preview") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = viewModel.getProfileJsonPath(),
                        style = MaterialTheme.typography.labelSmall,
                        color = VibrantViolet
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = rawJson,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showRawJsonDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun JsonSectionTitle(
    icon: ImageVector,
    title: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 2.dp, end = 2.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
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
}

@Composable
private fun ProfileJsonField(
    icon: ImageVector,
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    minLines: Int = 1,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        PurpleIconBadge(
            icon = icon,
            size = 38.dp,
            modifier = Modifier.padding(top = 8.dp)
        )
        Spacer(Modifier.width(10.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            placeholder = { Text(placeholder) },
            minLines = minLines,
            maxLines = 4,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .weight(1f)
                .testTag(testTag)
        )
    }
}
