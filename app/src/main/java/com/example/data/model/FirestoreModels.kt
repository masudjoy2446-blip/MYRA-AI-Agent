package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String? = null,
    val preferredModel: String = "gemini-3.8-flash",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = "user",
    val content: String = "",
    val mode: String = "chat",
    val modelUsed: String = "gemini-3.8-flash",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AiMemory(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val content: String = "",
    val category: String = "fact",
    val pinned: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AutomationWorkflow(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val triggerType: String = "manual",
    val voicePhrase: String = "",
    val scheduleTime: String = "",
    val actionType: String = "ai_briefing",
    val actionParam: String = "",
    val enabled: Boolean = true,
    val runCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GeneratedWebsite(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val prompt: String = "",
    val htmlCode: String = "",
    val cssCode: String = "",
    val jsCode: String = "",
    val deployGuide: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PersonalProfileVault(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fullName: String = "",
    val nickname: String = "",
    val dateOfBirth: String = "",
    val morningRoutine: String = "",
    val afternoonRoutine: String = "",
    val nightRoutine: String = "",
    val foodRoutine: String = "",
    val medicineRoutine: String = "",
    val likes: String = "",
    val dislikes: String = "",
    val extraNotes: String = "",
    val updatedAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AssistantConfigVault(
    @DocumentId val id: String = "",
    val userId: String = "",
    val assistantName: String = "MYRA",
    val personalityId: String = "friendly",
    val customPersonalityPrompt: String = "",
    val responseStyle: String = "Detailed",
    val voicePreset: String = "Aoede - Breezy",
    val voiceVolumePercent: Int = 100,
    val selectedEngineId: String = "gemini-3.8-flash",
    val openRouterApiKey: String = "",
    val openRouterModel: String = "openai/gpt-4o-mini",
    val groqApiKeys: String = "",
    val geminiApiKey: String = "",
    val elevenLabsApiKey: String = "",
    val voiceLanguageTag: String = "bn-BD",
    val autoSpeakReplies: Boolean = true,
    val wakeWordEnabled: Boolean = false,
    val speechRate: Double = 1.0,
    val darkTheme: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

