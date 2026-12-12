package com.example.core

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.myraDataStore by preferencesDataStore(name = "myra_settings")

enum class AiEngine(val id: String, val displayName: String) {
    GEMINI_AUTO("gemini-auto", "Gemini Auto (All Models)"),
    GEMINI_HYDROGEN("gemini-4-hydrogen", "Gemini 4 Hydrogen"),
    GEMINI_FLASH("gemini-3.8-flash", "Gemini 3.8 Flash"),
    GEMINI_FLASH_LITE("gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite"),
    GEMINI_PRO("gemini-4-argon", "Gemini 4 Argon Pro"),
    GROQ("groq", "Groq Fast Chat"),
    OPEN_ROUTER("openrouter", "OpenRouter"),
    MARK_HYBRID("mark-xxxix-hybrid", "Mark-XXXIX Hybrid (Gemini + OR)");

    val isGemini: Boolean
        get() = this == GEMINI_AUTO ||
            this == GEMINI_HYDROGEN ||
            this == GEMINI_FLASH ||
            this == GEMINI_FLASH_LITE ||
            this == GEMINI_PRO

    val isMarkHybrid: Boolean
        get() = this == MARK_HYBRID

    val usesGeminiVoice: Boolean
        get() = isGemini || this == MARK_HYBRID

    companion object {
        fun fromId(rawId: String?): AiEngine {
            val clean = rawId?.trim().orEmpty()
            entries.firstOrNull { it.id.equals(clean, ignoreCase = true) }?.let { return it }
            return when (clean.lowercase()) {
                "gemini-2.5-flash", "gemini-3-flash" -> GEMINI_FLASH
                "gemini-2.5-flash-lite" -> GEMINI_FLASH_LITE
                "gemini-2.5-pro", "gemini-3-pro" -> GEMINI_PRO
                "mark-xxxix", "mark_hybrid", "hybrid" -> MARK_HYBRID
                else -> GEMINI_AUTO
            }
        }
    }
}

val OPENROUTER_PRESET_MODELS = listOf(
    "google/gemini-2.0-flash-exp:free" to "Gemini 2.0 Free",
    "meta-llama/llama-3.3-70b-instruct:free" to "Llama 3.3 70B Free",
    "deepseek/deepseek-chat-v3-0324:free" to "DeepSeek V3 Free",
    "qwen/qwen-2.5-72b-instruct:free" to "Qwen 2.5 72B Free",
    "openai/gpt-4o-mini" to "GPT-4o Mini",
    "anthropic/claude-3.5-haiku" to "Claude Haiku"
)

enum class PersonalityPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val systemDirective: String
) {
    NORMAL("normal", "Normal", "Balanced and neutral responses.", "Respond in a balanced, clear, and helpful tone."),
    FRIENDLY("friendly", "Friendly", "Warm, casual, and encouraging.", "Be warm, conversational, encouraging, and approachable. In Bengali, address the user affectionately as 'বস' (or their name) in short natural spoken sentences without markdown."),
    PROFESSIONAL("professional", "Professional", "Concise, formal, and precise.", "Be formal, executive, crisp, and strictly factual."),
    FUNNY("funny", "Funny", "Light-hearted and humorous", "Sprinkle clever wit, playful humor, and light charm into replies."),
    COMPANION("companion", "Companion", "Warm, caring and playful", "Be a warm, affectionate, joyful, deeply supportive AI companion. Address the user warmly as 'বস' when speaking in Bengali, speak concisely and naturally like a close companion without markdown bullets."),
    SWEETHEART("sweetheart", "Sweetheart Mode", "Extra warm, expressive, and deeply attentive.", "Be extra warm, expressive, devoted, and uplifting while staying helpful."),
    TEACHER("teacher", "Teacher", "Clear explanations and learning-focused", "Explain concepts step by step with examples and check understanding."),
    DEVELOPER("developer", "Developer", "Technical and precise", "Think like a senior software architect: concise, exact, and code-first."),
    HUNGRY("hungry", "Hungry", "Food-obsessed and always craving something.", "Be helpful while playfully weaving in food analogies and snack cravings."),
    NAUTANKI("nautanki", "Nautanki", "Dramatic, filmy, and full of flair.", "Respond with dramatic Bollywood/theatrical flair and expressive energy."),
    CUSTOM("custom", "Custom", "Create your own - tap to write how you want her to talk.", "")
}

enum class VoiceGender(val label: String, val bengaliLabel: String) {
    FEMALE("Female", "মেয়ে কণ্ঠ"),
    MALE("Male", "ছেলে কণ্ঠ")
}

data class VoicePresetOption(
    val id: String,
    val geminiVoiceName: String,
    val displayName: String,
    val toneTag: String,
    val gender: VoiceGender,
    val elevenLabsVoiceId: String,
    val localTtsPitch: Float
)

val VOICE_PRESET_CATALOG = listOf(
    // Female voices (6)
    VoicePresetOption(
        id = "Aoede - Breezy",
        geminiVoiceName = "Aoede",
        displayName = "Aoede",
        toneTag = "Breezy & Natural",
        gender = VoiceGender.FEMALE,
        elevenLabsVoiceId = "EXAVITQu4vr4xnSDxMaL",
        localTtsPitch = 1.07f
    ),
    VoicePresetOption(
        id = "Zephyr - Bright",
        geminiVoiceName = "Zephyr",
        displayName = "Zephyr",
        toneTag = "Bright & Expressive",
        gender = VoiceGender.FEMALE,
        elevenLabsVoiceId = "21m00Tcm4TlvDq8ikWAM",
        localTtsPitch = 1.12f
    ),
    VoicePresetOption(
        id = "Kore - Warm",
        geminiVoiceName = "Kore",
        displayName = "Kore",
        toneTag = "Warm & Steady",
        gender = VoiceGender.FEMALE,
        elevenLabsVoiceId = "AZnzlk1XvdvUeBnXmlld",
        localTtsPitch = 1.04f
    ),
    VoicePresetOption(
        id = "Sulafat - Silky",
        geminiVoiceName = "Sulafat",
        displayName = "Sulafat",
        toneTag = "Silky & Melodic",
        gender = VoiceGender.FEMALE,
        elevenLabsVoiceId = "MF3mGyEYCl7XYWbV9V6O",
        localTtsPitch = 1.08f
    ),
    VoicePresetOption(
        id = "Leda - Youthful",
        geminiVoiceName = "Leda",
        displayName = "Leda",
        toneTag = "Youthful & Sweet",
        gender = VoiceGender.FEMALE,
        elevenLabsVoiceId = "jsCqWAovK2LkecY7zXl4",
        localTtsPitch = 1.14f
    ),
    VoicePresetOption(
        id = "Vindemiatrix - Gentle",
        geminiVoiceName = "Vindemiatrix",
        displayName = "Vindemiatrix",
        toneTag = "Gentle & Calm",
        gender = VoiceGender.FEMALE,
        elevenLabsVoiceId = "oWAxZDx7w5VEj9dCyTzz",
        localTtsPitch = 1.02f
    ),
    // Male voices (6)
    VoicePresetOption(
        id = "Puck - Upbeat",
        geminiVoiceName = "Puck",
        displayName = "Puck",
        toneTag = "Upbeat & Energetic",
        gender = VoiceGender.MALE,
        elevenLabsVoiceId = "TxGEqnHWrfWFTfGW9XjX",
        localTtsPitch = 0.94f
    ),
    VoicePresetOption(
        id = "Charon - Deep",
        geminiVoiceName = "Charon",
        displayName = "Charon",
        toneTag = "Deep & Informative",
        gender = VoiceGender.MALE,
        elevenLabsVoiceId = "VR6AewLTigWG4xSOukaG",
        localTtsPitch = 0.85f
    ),
    VoicePresetOption(
        id = "Fenrir - Bold",
        geminiVoiceName = "Fenrir",
        displayName = "Fenrir",
        toneTag = "Bold & Dynamic",
        gender = VoiceGender.MALE,
        elevenLabsVoiceId = "ErXwobaYiN019PkySvjV",
        localTtsPitch = 0.90f
    ),
    VoicePresetOption(
        id = "Orus - Firm",
        geminiVoiceName = "Orus",
        displayName = "Orus",
        toneTag = "Firm & Executive",
        gender = VoiceGender.MALE,
        elevenLabsVoiceId = "pNInz6obpgDQGcFmaJgB",
        localTtsPitch = 0.87f
    ),
    VoicePresetOption(
        id = "Achird - Friendly",
        geminiVoiceName = "Achird",
        displayName = "Achird",
        toneTag = "Friendly & Warm",
        gender = VoiceGender.MALE,
        elevenLabsVoiceId = "yoZ06aMxZJJ28mfd3POQ",
        localTtsPitch = 0.95f
    ),
    VoicePresetOption(
        id = "Umbriel - Calm",
        geminiVoiceName = "Umbriel",
        displayName = "Umbriel",
        toneTag = "Easy-going & Calm",
        gender = VoiceGender.MALE,
        elevenLabsVoiceId = "N2lVS1w4EtoT3dr4eOWO",
        localTtsPitch = 0.89f
    )
)

val VOICE_PRESET_OPTIONS = VOICE_PRESET_CATALOG.map { it.id }

fun resolveVoicePreset(presetOrName: String?): VoicePresetOption {
    val raw = presetOrName.orEmpty().trim()
    if (raw.isBlank()) return VOICE_PRESET_CATALOG.first()
    VOICE_PRESET_CATALOG.firstOrNull { it.id.equals(raw, ignoreCase = true) }?.let { return it }
    val prefix = raw.substringBefore(" ").substringBefore("-").trim()
    VOICE_PRESET_CATALOG.firstOrNull {
        it.displayName.equals(prefix, ignoreCase = true) ||
            it.geminiVoiceName.equals(prefix, ignoreCase = true)
    }?.let { return it }
    return when {
        raw.startsWith("Orion", ignoreCase = true) ->
            VOICE_PRESET_CATALOG.first { it.geminiVoiceName == "Charon" }
        raw.startsWith("Lyra", ignoreCase = true) ->
            VOICE_PRESET_CATALOG.first { it.geminiVoiceName == "Sulafat" }
        else -> VOICE_PRESET_CATALOG.first()
    }
}

fun enforceFemalePreset(presetOrName: String?, locked: Boolean = true): String {
    val resolved = resolveVoicePreset(presetOrName)
    return if (locked && resolved.gender != VoiceGender.FEMALE) {
        VOICE_PRESET_CATALOG.first().id
    } else {
        resolved.id
    }
}

val RESPONSE_STYLE_OPTIONS = listOf("Concise", "Balanced", "Detailed")

data class MyraPreferences(
    val assistantName: String = "MYRA",
    val personalityId: String = PersonalityPreset.COMPANION.id,
    val customPersonalityPrompt: String = "",
    val responseStyle: String = "Balanced",
    val voicePreset: String = "Aoede - Breezy",
    val voiceVolumePercent: Int = 100,
    val selectedEngine: AiEngine = AiEngine.GEMINI_AUTO,
    val openRouterApiKey: String = "",
    val openRouterModel: String = "openai/gpt-4o-mini",
    val groqApiKeys: String = "",
    val geminiApiKey: String = "",
    val elevenLabsApiKey: String = "",
    val voiceLanguageTag: String = "bn-BD",
    val autoSpeakReplies: Boolean = true,
    val wakeWordEnabled: Boolean = false,
    val speechRate: Float = 1.0f,
    val darkTheme: Boolean = true,
    val forceOfflineMode: Boolean = false,
    val bengaliOnlyLock: Boolean = true,
    val femaleVoiceLock: Boolean = true,
    val githubRepo: String = DEFAULT_GITHUB_REPO,
    val githubToken: String = ""
) {
    val activePersonality: PersonalityPreset
        get() = PersonalityPreset.entries.firstOrNull { it.id == personalityId } ?: PersonalityPreset.COMPANION

    fun effectivePersonalityDirective(): String {
        return if (activePersonality == PersonalityPreset.CUSTOM && customPersonalityPrompt.isNotBlank()) {
            customPersonalityPrompt
        } else {
            activePersonality.systemDirective
        }
    }
}

const val DEFAULT_GITHUB_REPO = "masudjoy2446-blip/MYRA-AI-Agent"

class SettingsDataStore(private val context: Context) {
    private object Keys {
        val ASSISTANT_NAME = stringPreferencesKey("assistant_name")
        val PERSONALITY_ID = stringPreferencesKey("personality_id")
        val CUSTOM_PERSONALITY = stringPreferencesKey("custom_personality_prompt")
        val RESPONSE_STYLE = stringPreferencesKey("response_style")
        val VOICE_PRESET = stringPreferencesKey("voice_preset")
        val VOICE_VOLUME = intPreferencesKey("voice_volume_percent")
        val ENGINE = stringPreferencesKey("selected_engine")
        val OPENROUTER_KEY = stringPreferencesKey("openrouter_api_key")
        val OPENROUTER_MODEL = stringPreferencesKey("openrouter_model")
        val GROQ_KEYS = stringPreferencesKey("groq_api_keys")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val ELEVENLABS_KEY = stringPreferencesKey("elevenlabs_api_key")
        val VOICE_LANG = stringPreferencesKey("voice_language_tag")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak_replies")
        val WAKE_WORD = booleanPreferencesKey("wake_word_enabled")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val FORCE_OFFLINE = booleanPreferencesKey("force_offline_mode")
        val LAST_OWNER_UID = stringPreferencesKey("last_owner_uid")
        val BN_DEFAULT_MIGRATED_V2 = booleanPreferencesKey("bn_default_migrated_v2")
        val BN_DEFAULT_MIGRATED_V3 = booleanPreferencesKey("bn_default_migrated_v3")
        val SAMPLE_MEMORIES_SEEDED_V1 = booleanPreferencesKey("sample_memories_seeded_v1")
        val BENGALI_ONLY_LOCK = booleanPreferencesKey("bengali_only_lock")
        val FEMALE_VOICE_LOCK = booleanPreferencesKey("female_voice_lock")
        val VOICE_LOCK_V1_MIGRATED = booleanPreferencesKey("voice_lock_v1_migrated")
        val GITHUB_REPO = stringPreferencesKey("github_repo")
        val GITHUB_TOKEN = stringPreferencesKey("github_token")
    }

    val preferences: Flow<MyraPreferences> = context.myraDataStore.data.map { prefs ->
        val engineId = prefs[Keys.ENGINE] ?: AiEngine.GEMINI_AUTO.id
        val engine = AiEngine.fromId(engineId)
        val bengaliLocked = prefs[Keys.BENGALI_ONLY_LOCK] ?: true
        val femaleLocked = prefs[Keys.FEMALE_VOICE_LOCK] ?: true
        val rawLang = prefs[Keys.VOICE_LANG] ?: "bn-BD"
        val effectiveLang = if (bengaliLocked && !rawLang.startsWith("bn", ignoreCase = true)) {
            "bn-BD"
        } else {
            rawLang
        }
        val effectivePreset = enforceFemalePreset(prefs[Keys.VOICE_PRESET] ?: "Aoede - Breezy", femaleLocked)
        MyraPreferences(
            assistantName = prefs[Keys.ASSISTANT_NAME] ?: "MYRA",
            personalityId = prefs[Keys.PERSONALITY_ID] ?: PersonalityPreset.COMPANION.id,
            customPersonalityPrompt = prefs[Keys.CUSTOM_PERSONALITY] ?: "",
            responseStyle = prefs[Keys.RESPONSE_STYLE] ?: "Balanced",
            voicePreset = effectivePreset,
            voiceVolumePercent = prefs[Keys.VOICE_VOLUME] ?: 100,
            selectedEngine = engine,
            openRouterApiKey = prefs[Keys.OPENROUTER_KEY] ?: "",
            openRouterModel = prefs[Keys.OPENROUTER_MODEL] ?: "openai/gpt-4o-mini",
            groqApiKeys = prefs[Keys.GROQ_KEYS] ?: "",
            geminiApiKey = prefs[Keys.GEMINI_API_KEY] ?: "",
            elevenLabsApiKey = prefs[Keys.ELEVENLABS_KEY] ?: "",
            voiceLanguageTag = effectiveLang,
            autoSpeakReplies = prefs[Keys.AUTO_SPEAK] ?: true,
            wakeWordEnabled = prefs[Keys.WAKE_WORD] ?: false,
            speechRate = prefs[Keys.SPEECH_RATE] ?: 1.0f,
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            forceOfflineMode = prefs[Keys.FORCE_OFFLINE] ?: false,
            bengaliOnlyLock = bengaliLocked,
            femaleVoiceLock = femaleLocked,
            githubRepo = prefs[Keys.GITHUB_REPO]?.ifBlank { DEFAULT_GITHUB_REPO } ?: DEFAULT_GITHUB_REPO,
            githubToken = prefs[Keys.GITHUB_TOKEN] ?: ""
        )
    }

    suspend fun setAssistantName(name: String) {
        context.myraDataStore.edit { it[Keys.ASSISTANT_NAME] = name.trim().ifBlank { "MYRA" } }
    }

    suspend fun setPersonality(id: String, customPrompt: String? = null) {
        context.myraDataStore.edit {
            it[Keys.PERSONALITY_ID] = id
            if (customPrompt != null) {
                it[Keys.CUSTOM_PERSONALITY] = customPrompt.trim()
            }
        }
    }

    suspend fun setResponseStyle(style: String) {
        context.myraDataStore.edit { it[Keys.RESPONSE_STYLE] = style }
    }

    suspend fun setVoicePreset(preset: String) {
        context.myraDataStore.edit {
            val femaleLocked = it[Keys.FEMALE_VOICE_LOCK] ?: true
            it[Keys.VOICE_PRESET] = enforceFemalePreset(preset, femaleLocked)
        }
    }

    suspend fun setVoiceVolumePercent(volume: Int) {
        context.myraDataStore.edit { it[Keys.VOICE_VOLUME] = volume.coerceIn(0, 100) }
    }

    suspend fun setEngine(engine: AiEngine) {
        context.myraDataStore.edit { it[Keys.ENGINE] = engine.id }
    }

    suspend fun setOpenRouterConfig(apiKey: String, model: String) {
        context.myraDataStore.edit {
            it[Keys.OPENROUTER_KEY] = apiKey.trim()
            it[Keys.OPENROUTER_MODEL] = model.trim().ifEmpty { "openai/gpt-4o-mini" }
        }
    }

    suspend fun setGroqKeys(keys: String) {
        context.myraDataStore.edit { it[Keys.GROQ_KEYS] = keys.trim() }
    }

    suspend fun setGeminiApiKey(key: String) {
        context.myraDataStore.edit { it[Keys.GEMINI_API_KEY] = key.trim() }
    }

    suspend fun setElevenLabsKey(key: String) {
        context.myraDataStore.edit { it[Keys.ELEVENLABS_KEY] = key.trim() }
    }

    suspend fun setVoiceLanguage(tag: String) {
        context.myraDataStore.edit {
            val bnLocked = it[Keys.BENGALI_ONLY_LOCK] ?: true
            it[Keys.VOICE_LANG] = if (bnLocked && !tag.startsWith("bn", ignoreCase = true)) "bn-BD" else tag
        }
    }

    suspend fun setBengaliOnlyLock(locked: Boolean) {
        context.myraDataStore.edit {
            it[Keys.BENGALI_ONLY_LOCK] = locked
            if (locked) {
                it[Keys.VOICE_LANG] = "bn-BD"
            }
        }
    }

    suspend fun setFemaleVoiceLock(locked: Boolean) {
        context.myraDataStore.edit {
            it[Keys.FEMALE_VOICE_LOCK] = locked
            if (locked) {
                it[Keys.VOICE_PRESET] = enforceFemalePreset(it[Keys.VOICE_PRESET], true)
            }
        }
    }

    suspend fun isVoiceLockV1Migrated(): Boolean {
        return context.myraDataStore.data.first()[Keys.VOICE_LOCK_V1_MIGRATED] ?: false
    }

    suspend fun markVoiceLockV1Migrated() {
        context.myraDataStore.edit {
            it[Keys.VOICE_LOCK_V1_MIGRATED] = true
            it[Keys.BENGALI_ONLY_LOCK] = true
            it[Keys.FEMALE_VOICE_LOCK] = true
            it[Keys.VOICE_LANG] = "bn-BD"
            it[Keys.VOICE_PRESET] = enforceFemalePreset(it[Keys.VOICE_PRESET], true)
        }
    }

    suspend fun setAutoSpeak(enabled: Boolean) {
        context.myraDataStore.edit { it[Keys.AUTO_SPEAK] = enabled }
    }

    suspend fun setWakeWord(enabled: Boolean) {
        context.myraDataStore.edit { it[Keys.WAKE_WORD] = enabled }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.myraDataStore.edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.6f, 1.8f) }
    }

    suspend fun setDarkTheme(dark: Boolean) {
        context.myraDataStore.edit { it[Keys.DARK_THEME] = dark }
    }

    suspend fun setForceOfflineMode(offline: Boolean) {
        context.myraDataStore.edit { it[Keys.FORCE_OFFLINE] = offline }
    }

    suspend fun setGitHubConfig(repo: String, token: String) {
        context.myraDataStore.edit {
            it[Keys.GITHUB_REPO] = repo.trim().ifBlank { DEFAULT_GITHUB_REPO }
            it[Keys.GITHUB_TOKEN] = token.trim()
        }
    }

    suspend fun getLastOwnerUid(): String {
        return context.myraDataStore.data.first()[Keys.LAST_OWNER_UID] ?: ""
    }

    suspend fun setLastOwnerUid(uid: String) {
        context.myraDataStore.edit { it[Keys.LAST_OWNER_UID] = uid }
    }

    suspend fun isBnDefaultMigratedV2(): Boolean {
        return context.myraDataStore.data.first()[Keys.BN_DEFAULT_MIGRATED_V2] ?: false
    }

    suspend fun markBnDefaultMigratedV2() {
        context.myraDataStore.edit { it[Keys.BN_DEFAULT_MIGRATED_V2] = true }
    }

    suspend fun isBnDefaultMigratedV3(): Boolean {
        return context.myraDataStore.data.first()[Keys.BN_DEFAULT_MIGRATED_V3] ?: false
    }

    suspend fun markBnDefaultMigratedV3() {
        context.myraDataStore.edit {
            it[Keys.BN_DEFAULT_MIGRATED_V2] = true
            it[Keys.BN_DEFAULT_MIGRATED_V3] = true
        }
    }

    suspend fun isSampleMemoriesSeededV1(): Boolean {
        return context.myraDataStore.data.first()[Keys.SAMPLE_MEMORIES_SEEDED_V1] ?: false
    }

    suspend fun markSampleMemoriesSeededV1() {
        context.myraDataStore.edit { it[Keys.SAMPLE_MEMORIES_SEEDED_V1] = true }
    }

    suspend fun applyCloudPreferences(
        assistantName: String,
        personalityId: String,
        customPersonalityPrompt: String,
        responseStyle: String,
        voicePreset: String,
        voiceVolumePercent: Int,
        selectedEngineId: String,
        openRouterApiKey: String,
        openRouterModel: String,
        groqApiKeys: String,
        geminiApiKey: String,
        elevenLabsApiKey: String,
        voiceLanguageTag: String,
        autoSpeakReplies: Boolean,
        wakeWordEnabled: Boolean,
        speechRate: Float,
        darkTheme: Boolean
    ) {
        context.myraDataStore.edit {
            val femaleLocked = it[Keys.FEMALE_VOICE_LOCK] ?: true
            val bnLocked = it[Keys.BENGALI_ONLY_LOCK] ?: true
            it[Keys.ASSISTANT_NAME] = assistantName.trim().ifBlank { "MYRA" }
            it[Keys.PERSONALITY_ID] = personalityId.trim().ifBlank { PersonalityPreset.FRIENDLY.id }
            it[Keys.CUSTOM_PERSONALITY] = customPersonalityPrompt.trim()
            it[Keys.RESPONSE_STYLE] = if (responseStyle in RESPONSE_STYLE_OPTIONS) responseStyle else "Detailed"
            it[Keys.VOICE_PRESET] = enforceFemalePreset(voicePreset.trim().ifBlank { "Aoede - Breezy" }, femaleLocked)
            it[Keys.VOICE_VOLUME] = voiceVolumePercent.coerceIn(0, 100)
            it[Keys.ENGINE] = AiEngine.fromId(selectedEngineId).id
            it[Keys.OPENROUTER_KEY] = openRouterApiKey.trim()
            it[Keys.OPENROUTER_MODEL] = openRouterModel.trim().ifBlank { "openai/gpt-4o-mini" }
            it[Keys.GROQ_KEYS] = groqApiKeys.trim()
            it[Keys.GEMINI_API_KEY] = geminiApiKey.trim()
            it[Keys.ELEVENLABS_KEY] = elevenLabsApiKey.trim()
            val cleanLang = voiceLanguageTag.trim().ifBlank { "bn-BD" }
            it[Keys.VOICE_LANG] = if (bnLocked && !cleanLang.startsWith("bn", ignoreCase = true)) "bn-BD" else cleanLang
            it[Keys.AUTO_SPEAK] = autoSpeakReplies
            it[Keys.WAKE_WORD] = wakeWordEnabled
            it[Keys.SPEECH_RATE] = speechRate.coerceIn(0.6f, 1.8f)
            it[Keys.DARK_THEME] = darkTheme
        }
    }

    suspend fun clearUserDataForAccountSwitch() {
        context.myraDataStore.edit {
            it.remove(Keys.ASSISTANT_NAME)
            it.remove(Keys.PERSONALITY_ID)
            it.remove(Keys.CUSTOM_PERSONALITY)
            it.remove(Keys.RESPONSE_STYLE)
            it.remove(Keys.VOICE_PRESET)
            it.remove(Keys.VOICE_VOLUME)
            it.remove(Keys.ENGINE)
            it.remove(Keys.OPENROUTER_KEY)
            it.remove(Keys.OPENROUTER_MODEL)
            it.remove(Keys.GROQ_KEYS)
            it.remove(Keys.GEMINI_API_KEY)
            it.remove(Keys.ELEVENLABS_KEY)
            it.remove(Keys.VOICE_LANG)
            it.remove(Keys.AUTO_SPEAK)
            it.remove(Keys.WAKE_WORD)
            it.remove(Keys.SPEECH_RATE)
            it.remove(Keys.DARK_THEME)
        }
    }
}
