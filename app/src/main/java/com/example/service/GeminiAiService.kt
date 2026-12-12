package com.example.service

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.core.AiEngine
import com.example.core.SettingsDataStore
import com.example.data.model.AiMemory
import com.example.data.model.AssistantCommandAction
import com.example.data.model.ChatMessage
import com.example.data.model.NewsArticle
import com.example.data.model.SmartReplySet
import com.example.data.model.VisionAnalysisResult
import com.example.data.model.WebsiteGenerationResult
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class VoiceAudioTurnResult(
    val transcript: String,
    val intentType: String,
    val target: String,
    val value: String,
    val spokenReply: String,
    val memoryTitle: String? = null,
    val memoryContent: String? = null,
    val memoryCategory: String = "fact",
    val profileField: String? = null,
    val profileValue: String? = null
)

class GeminiAiService(
    private val settingsStore: SettingsDataStore? = null
) {

    companion object {
        private const val TAG = "GeminiAiService"

        private val FIREBASE_VOICE_FAST_MODELS = listOf(
            "gemini-3.5-flash-lite",
            "gemini-3.8-flash",
            "gemini-4-hydrogen",
            "gemini-4-argon"
        )

        private val FIREBASE_ACTIVE_MODELS = listOf(
            "gemini-4-hydrogen",
            "gemini-3.8-flash",
            "gemini-3.5-flash-lite",
            "gemini-4-argon"
        )

        private val FIREBASE_PRO_MODELS = listOf(
            "gemini-4-argon",
            "gemini-4-hydrogen",
            "gemini-3.8-flash",
            "gemini-3.5-flash-lite"
        )

        private val FIREBASE_STT_MODELS = listOf(
            "gemini-3.5-flash-lite",
            "gemini-3.8-flash",
            "gemini-4-hydrogen"
        )

        private val REST_DEFAULT_MODELS = listOf(
            "gemini-4-hydrogen",
            "gemini-3.8-flash",
            "gemini-3.5-flash-lite",
            "gemini-2.5-flash",
            "gemini-2.5-flash-lite",
            "gemini-4-argon",
            "gemini-2.5-pro"
        )

        private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:404|408|429|500|502|503|504)\\b")
        private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "rate-limit",
            "limit exceeded",
            "too many requests",
            "retry in",
            "deadline exceeded",
            "timed out",
            "timeout",
            "empty response",
            "empty stream",
            "not found",
            "not supported for generatecontent"
        )

        private val BANGLISH_WORD_REGEX = Regex(
            "\\b(tumi|tumme|tu\\s+me|keba|kemon|kmn|acho|achho|accho|aco|achi|aachi|ami|amake|tomake|tomar|amar|dekhte|bolte|paro|koro|karo|korbo|korchi|ekhane|ekhon|kotha|kothay|ki\\s+obostha|ki\\s+khobor|khobor|keno|bhalo|valo|accha|asha|cholo|jao|dao|nao|khao|khai|bujhte|parchi|parchina|parchhi|bolen|bolun|shuno|thamo|khulo|kholo|chalao|chalu|pathao|likho|mora|monay|mon\\s+rekho|bangla|bengali|bhai|apu|apni|apnar)\\b"
        )

        fun isLikelyPhoneticBanglish(text: String): Boolean {
            val bnCount = text.count { it in '\u0980'..'\u09FF' }
            if (bnCount > 0) return false
            val lower = text.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim()
            if (lower.isBlank()) return false
            if (BANGLISH_WORD_REGEX.containsMatchIn(lower)) return true
            // Catch fragmented phonetic Banglish like "Tu me keba na co" (many short 2-4 letter non-English CV chunks)
            val tokens = lower.split(' ').filter { it.isNotBlank() }
            val commonShortEnglish = setOf(
                "hi", "hey", "ok", "okay", "yes", "no", "go", "to", "in", "on", "at", "is", "it", "do", "me", "my", "we",
                "you", "are", "the", "and", "for", "can", "you", "who", "how", "what", "when", "why", "open", "play",
                "stop", "call", "send", "post", "chat", "home", "back", "next", "help", "time", "date", "news", "apps"
            )
            if (tokens.size >= 3) {
                val unknownShortCount = tokens.count { it.length in 2..4 && it !in commonShortEnglish }
                if (unknownShortCount >= 3 && unknownShortCount * 2 >= tokens.size) {
                    return true
                }
            }
            return false
        }

        fun thinkingLevelForModel(modelId: String): ThinkingLevel {
            return when (modelId.lowercase(Locale.ROOT)) {
                "gemini-3.5-flash-lite" -> ThinkingLevel.MINIMAL
                // gemini-4-hydrogen, gemini-3.8-flash, and gemini-4-argon reject MINIMAL with HTTP 400
                else -> ThinkingLevel.LOW
            }
        }
    }

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(16, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build()
    }

    private val fastHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(7, TimeUnit.SECONDS)
            .build()
    }

    @Volatile
    var lastActiveGeminiModel: String = "gemini-3.5-flash-lite"
        private set

    @Volatile
    private var lastWorkingFirebaseModelId: String? = null

    @Volatile
    private var lastWorkingRestModelId: String? = null

    private val modelCooldownUntilMs = ConcurrentHashMap<String, Long>()
    private val discoveredRestModelsCache = ConcurrentHashMap<String, Pair<Long, List<String>>>()

    private val generalModels = ConcurrentHashMap<String, GenerativeModel>()
    private val voiceModels = ConcurrentHashMap<String, GenerativeModel>()
    private val voiceTurnModels = ConcurrentHashMap<String, GenerativeModel>()
    private val transcribeModels = ConcurrentHashMap<String, GenerativeModel>()
    private val commandModels = ConcurrentHashMap<String, GenerativeModel>()
    private val visionModels = ConcurrentHashMap<String, GenerativeModel>()
    private val websiteModels = ConcurrentHashMap<String, GenerativeModel>()
    private val smartReplyModels = ConcurrentHashMap<String, GenerativeModel>()
    private val ttsPcmCache = ConcurrentHashMap<String, ByteArray>()

    private fun getGeneralModel(modelId: String): GenerativeModel =
        generalModels.getOrPut(modelId) {
            Firebase.ai.generativeModel(
                modelName = modelId,
                generationConfig = generationConfig {
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = thinkingLevelForModel(modelId)
                    }
                }
            )
        }

    private fun getVoiceModel(modelId: String): GenerativeModel =
        voiceModels.getOrPut(modelId) {
            Firebase.ai.generativeModel(
                modelName = modelId,
                generationConfig = generationConfig {
                    maxOutputTokens = 280
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = thinkingLevelForModel(modelId)
                    }
                }
            )
        }

    private fun getTranscribeModel(modelId: String): GenerativeModel =
        transcribeModels.getOrPut(modelId) {
            Firebase.ai.generativeModel(
                modelName = modelId,
                generationConfig = generationConfig {
                    temperature = 0.0f
                    maxOutputTokens = 96
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = thinkingLevelForModel(modelId)
                    }
                }
            )
        }

    private val commandSchema = Schema.obj(
        properties = mapOf(
            "intentType" to Schema.enumeration(
                values = listOf(
                    "none",
                    "open_app",
                    "close_app",
                    "youtube_play",
                    "scroll_down",
                    "scroll_up",
                    "click_ui",
                    "analyze_screen",
                    "type_text",
                    "go_home",
                    "go_back",
                    "take_screenshot",
                    "schedule_task",
                    "set_volume",
                    "web_search",
                    "whatsapp_draft",
                    "whatsapp_call",
                    "whatsapp_video_call",
                    "facebook_post",
                    "place_call",
                    "create_file",
                    "save_memory",
                    "pc_copy",
                    "pc_paste",
                    "pc_shortcut",
                    "pc_type",
                    "pc_open_app",
                    "pc_click",
                    "bluetooth_connect",
                    "bluetooth_disconnect",
                    "bluetooth_scan",
                    "bt_remote_action"
                ),
                description = "Android, Bluetooth, or PC HID action intent detected from the user's natural language request, or 'none' if conversational."
            ),
            "target" to Schema.string(description = "App name, file name, contact name, or search query."),
            "value" to Schema.string(description = "Numeric volume 0-100, file contents, or message body."),
            "assistantReply" to Schema.string(description = "Natural, helpful MYRA response."),
            "memoryToSaveTitle" to Schema.string(description = "Short title if user shared a durable fact/preference to remember.", nullable = true),
            "memoryToSaveContent" to Schema.string(description = "Concise memory detail to persist.", nullable = true),
            "memoryCategory" to Schema.enumeration(
                values = listOf("preference", "fact", "project", "contact", "routine"),
                description = "Memory category if memoryToSaveTitle is provided."
            ),
            "profileUpdateField" to Schema.enumeration(
                values = listOf(
                    "none",
                    "fullName",
                    "birthDate",
                    "morningRoutine",
                    "afternoonRoutine",
                    "nightRoutine",
                    "foodRoutine",
                    "medicineRoutine",
                    "likes",
                    "dislikes",
                    "customNotes"
                ),
                description = "Structured personal JSON profile field if user shared/updated birthday, routine, food, medicine, or likes/dislikes."
            ),
            "profileUpdateValue" to Schema.string(
                description = "Clean concise value to save into the user's local JSON profile field.",
                nullable = true
            )
        ),
        optionalProperties = listOf(
            "memoryToSaveTitle",
            "memoryToSaveContent",
            "memoryCategory",
            "profileUpdateField",
            "profileUpdateValue"
        )
    )

    private fun getCommandModel(modelId: String): GenerativeModel =
        commandModels.getOrPut(modelId) {
            Firebase.ai.generativeModel(
                modelName = modelId,
                generationConfig = generationConfig {
                    responseMimeType = "application/json"
                    responseSchema = commandSchema
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = thinkingLevelForModel(modelId)
                    }
                }
            )
        }

    private val voiceTurnSchema = Schema.obj(
        properties = mapOf(
            "transcript" to Schema.string(description = "Verbatim transcription of user speech. In Bengali mode write strictly in Bengali Unicode script (বাংলা বর্ণমালা), or EMPTY if silent/unclear noise."),
            "intentType" to Schema.enumeration(
                values = listOf(
                    "none",
                    "open_app",
                    "close_app",
                    "youtube_play",
                    "scroll_down",
                    "scroll_up",
                    "click_ui",
                    "analyze_screen",
                    "type_text",
                    "go_home",
                    "go_back",
                    "take_screenshot",
                    "schedule_task",
                    "set_volume",
                    "web_search",
                    "whatsapp_draft",
                    "whatsapp_call",
                    "whatsapp_video_call",
                    "facebook_post",
                    "place_call",
                    "create_file",
                    "save_memory",
                    "pc_copy",
                    "pc_paste",
                    "pc_shortcut",
                    "pc_type",
                    "pc_open_app",
                    "pc_click",
                    "bluetooth_connect",
                    "bluetooth_disconnect",
                    "bluetooth_scan",
                    "bt_remote_action",
                    "live_web_answer"
                ),
                description = "Detected device/app/media/PC action or 'none'."
            ),
            "target" to Schema.string(description = "Clean app name, YouTube song/video query (never filler words like 'আজকে ঢুকে শোনাবা'), contact name, or target."),
            "value" to Schema.string(description = "Message body, volume 0-100, time HH:mm, or extra parameter."),
            "spokenReply" to Schema.string(description = "Warm, crisp, natural 1-2 sentence spoken response in Bangladeshi Bengali (বাংলা বর্ণমালা) without markdown or emojis."),
            "memoryTitle" to Schema.string(description = "Short memory title if user shared a durable personal fact/preference.", nullable = true),
            "memoryContent" to Schema.string(description = "Concise memory detail to persist.", nullable = true),
            "memoryCategory" to Schema.enumeration(
                values = listOf("preference", "fact", "project", "contact", "routine"),
                description = "Category when memoryTitle is set."
            ),
            "profileField" to Schema.enumeration(
                values = listOf(
                    "none", "fullName", "birthDate", "morningRoutine", "afternoonRoutine",
                    "nightRoutine", "foodRoutine", "medicineRoutine", "likes", "dislikes", "customNotes"
                ),
                description = "Personal profile JSON field to update or 'none'."
            ),
            "profileValue" to Schema.string(description = "Value for profileField if any.", nullable = true)
        ),
        optionalProperties = listOf(
            "memoryTitle",
            "memoryContent",
            "memoryCategory",
            "profileField",
            "profileValue"
        )
    )

    private fun getVoiceTurnModel(modelId: String): GenerativeModel =
        voiceTurnModels.getOrPut(modelId) {
            Firebase.ai.generativeModel(
                modelName = modelId,
                generationConfig = generationConfig {
                    temperature = 0.2f
                    maxOutputTokens = 896
                    responseMimeType = "application/json"
                    responseSchema = voiceTurnSchema
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = thinkingLevelForModel(modelId)
                    }
                }
            )
        }

    private val visionSchema = Schema.obj(
        properties = mapOf(
            "summary" to Schema.string(description = "Clear overall explanation of what is visible."),
            "detectedObjects" to Schema.array(
                items = Schema.string(),
                description = "Key objects, UI elements, or entities detected."
            ),
            "extractedText" to Schema.string(description = "All readable OCR text extracted from the image."),
            "sceneType" to Schema.string(description = "Short scene or UI category label."),
            "suggestedAction" to Schema.string(description = "Helpful next action or navigation suggestion.")
        )
    )

    private fun getVisionModel(modelId: String): GenerativeModel =
        visionModels.getOrPut(modelId) {
            Firebase.ai.generativeModel(
                modelName = modelId,
                generationConfig = generationConfig {
                    responseMimeType = "application/json"
                    responseSchema = visionSchema
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = thinkingLevelForModel(modelId)
                    }
                }
            )
        }

    private val websiteSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Clean website project title."),
            "htmlCode" to Schema.string(description = "Complete semantic HTML5 body/document content without external broken assets."),
            "cssCode" to Schema.string(description = "Responsive modern CSS3 styles."),
            "jsCode" to Schema.string(description = "Interactive vanilla JavaScript."),
            "deployGuide" to Schema.string(description = "Concise step-by-step deployment & publishing instructions.")
        )
    )

    private fun getWebsiteModel(modelId: String): GenerativeModel =
        websiteModels.getOrPut(modelId) {
            Firebase.ai.generativeModel(
                modelName = modelId,
                generationConfig = generationConfig {
                    responseMimeType = "application/json"
                    responseSchema = websiteSchema
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = thinkingLevelForModel(modelId)
                    }
                }
            )
        }

    private val smartRepliesSchema = Schema.obj(
        properties = mapOf(
            "casual" to Schema.string(description = "Friendly casual reply."),
            "professional" to Schema.string(description = "Polite professional reply."),
            "concise" to Schema.string(description = "Ultra-short direct reply.")
        )
    )

    private fun getSmartRepliesModel(modelId: String): GenerativeModel =
        smartReplyModels.getOrPut(modelId) {
            Firebase.ai.generativeModel(
                modelName = modelId,
                generationConfig = generationConfig {
                    responseMimeType = "application/json"
                    responseSchema = smartRepliesSchema
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = thinkingLevelForModel(modelId)
                    }
                }
            )
        }

    private suspend fun activeCustomGeminiKey(): String {
        return try {
            settingsStore?.preferences?.first()?.geminiApiKey?.trim().orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    private suspend fun activeSelectedEngine(explicitEngine: AiEngine?): AiEngine {
        if (explicitEngine != null) return explicitEngine
        return try {
            settingsStore?.preferences?.first()?.selectedEngine ?: AiEngine.GEMINI_AUTO
        } catch (_: Exception) {
            AiEngine.GEMINI_AUTO
        }
    }

    private fun markModelFailureCooldown(key: String, durationMs: Long = 45_000L) {
        modelCooldownUntilMs[key] = System.currentTimeMillis() + durationMs
    }

    private fun markFirebaseModelHealthy(modelId: String) {
        lastWorkingFirebaseModelId = modelId
        lastActiveGeminiModel = modelId
        modelCooldownUntilMs.remove("fb:$modelId")
    }

    private fun markRestModelHealthy(modelId: String) {
        lastWorkingRestModelId = modelId
        lastActiveGeminiModel = modelId
        modelCooldownUntilMs.remove("rest:$modelId")
    }

    private fun orderedFirebaseModels(
        engine: AiEngine,
        useProModel: Boolean,
        sttMode: Boolean = false,
        fastVoiceMode: Boolean = false
    ): List<String> {
        val baseList = when {
            sttMode -> FIREBASE_STT_MODELS
            useProModel || engine == AiEngine.GEMINI_PRO -> FIREBASE_PRO_MODELS
            fastVoiceMode -> FIREBASE_VOICE_FAST_MODELS
            else -> FIREBASE_ACTIVE_MODELS
        }
        val preferred = mutableListOf<String>()
        when (engine) {
            AiEngine.GEMINI_HYDROGEN -> preferred.add("gemini-4-hydrogen")
            AiEngine.GEMINI_FLASH -> preferred.add("gemini-3.8-flash")
            AiEngine.GEMINI_FLASH_LITE -> preferred.add("gemini-3.5-flash-lite")
            AiEngine.GEMINI_PRO -> preferred.add("gemini-4-argon")
            else -> {
                if (!sttMode && !useProModel && !fastVoiceMode) {
                    lastWorkingFirebaseModelId?.let { if (it in baseList) preferred.add(it) }
                }
            }
        }
        val combined = (preferred + baseList).distinct()
        val now = System.currentTimeMillis()
        val healthy = combined.filter { (modelCooldownUntilMs["fb:$it"] ?: 0L) <= now }
        val cooling = combined.filter { (modelCooldownUntilMs["fb:$it"] ?: 0L) > now }
        return healthy + cooling
    }

    private fun orderedRestModels(
        apiKey: String,
        engine: AiEngine,
        useProModel: Boolean,
        fastVoiceMode: Boolean = false
    ): List<String> {
        val discovered = discoverRestModels(apiKey)
        val defaults = if (fastVoiceMode) {
            listOf(
                "gemini-3.5-flash-lite",
                "gemini-3.8-flash",
                "gemini-2.5-flash-lite",
                "gemini-2.5-flash",
                "gemini-4-hydrogen"
            )
        } else {
            REST_DEFAULT_MODELS
        }
        val pool = if (fastVoiceMode) (defaults + discovered).distinct() else (discovered + defaults).distinct()
        val preferred = mutableListOf<String>()
        when (engine) {
            AiEngine.GEMINI_HYDROGEN -> preferred.add("gemini-4-hydrogen")
            AiEngine.GEMINI_FLASH -> preferred.add("gemini-3.8-flash")
            AiEngine.GEMINI_FLASH_LITE -> preferred.add("gemini-3.5-flash-lite")
            AiEngine.GEMINI_PRO -> {
                preferred.add("gemini-4-argon")
                preferred.add("gemini-2.5-pro")
            }
            else -> {
                if (!useProModel && !fastVoiceMode) {
                    lastWorkingRestModelId?.let { if (it in pool) preferred.add(it) }
                }
            }
        }
        if (useProModel) {
            preferred.add("gemini-4-argon")
            preferred.add("gemini-2.5-pro")
        }
        val combined = (preferred + pool).distinct()
        val now = System.currentTimeMillis()
        val healthy = combined.filter { (modelCooldownUntilMs["rest:$it"] ?: 0L) <= now }
        val cooling = combined.filter { (modelCooldownUntilMs["rest:$it"] ?: 0L) > now }
        return healthy + cooling
    }

    private fun discoverRestModels(apiKey: String): List<String> {
        val cacheKey = apiKey.takeLast(10)
        val now = System.currentTimeMillis()
        discoveredRestModelsCache[cacheKey]?.let { (ts, cached) ->
            if (now - ts < 600_000L && cached.isNotEmpty()) {
                return cached
            }
        }
        return try {
            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models?key=$apiKey")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("models") ?: return emptyList()
                val usable = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val methods = item.optJSONArray("supportedGenerationMethods")
                    var supportsGenerate = false
                    if (methods != null) {
                        for (m in 0 until methods.length()) {
                            if (methods.optString(m) == "generateContent") {
                                supportsGenerate = true
                                break
                            }
                        }
                    }
                    if (!supportsGenerate) continue
                    val id = item.optString("name").removePrefix("models/").trim()
                    val lower = id.lowercase(Locale.ROOT)
                    if (id.isNotBlank() &&
                        lower.contains("gemini") &&
                        !lower.contains("tts") &&
                        !lower.contains("embedding") &&
                        !lower.contains("imagen") &&
                        !lower.contains("aqa")
                    ) {
                        usable.add(id)
                    }
                }
                val prioritized = usable.sortedWith(
                    compareBy<String>(
                        { m ->
                            val l = m.lowercase(Locale.ROOT)
                            when {
                                l.contains("4-hydrogen") -> 0
                                l.contains("3.8-flash") -> 1
                                l.contains("3.5-flash-lite") -> 2
                                l.contains("2.5-flash") && !l.contains("lite") -> 3
                                l.contains("2.5-flash-lite") -> 4
                                l.contains("3") && l.contains("flash") -> 5
                                l.contains("4-argon") -> 6
                                l.contains("2.5-pro") -> 7
                                l.contains("flash") -> 8
                                l.contains("pro") -> 9
                                else -> 10
                            }
                        },
                        { it }
                    )
                )
                if (prioritized.isNotEmpty()) {
                    discoveredRestModelsCache[cacheKey] = now to prioritized
                }
                prioritized
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun streamConversation(
        prompt: String,
        history: List<ChatMessage>,
        memories: List<AiMemory>,
        deepResearch: Boolean,
        useProModel: Boolean,
        assistantName: String = "MYRA",
        personalityDirective: String = "Be warm, conversational, and helpful.",
        responseStyle: String = "Balanced",
        personalProfileContext: String = "",
        isVoiceMode: Boolean = false,
        screenContext: String = "",
        preferredEngine: AiEngine? = null,
        preferredLanguageTag: String = "bn-BD"
    ): Flow<String> = flow {
        val nowFormatted = SimpleDateFormat("dd MMMM yyyy, EEEE, hh:mm a", Locale.US).format(Date())
        val isBengaliLocked = preferredLanguageTag.startsWith("bn", ignoreCase = true) ||
            prompt.any { it in '\u0980'..'\u09FF' }
        val memoryContext = if (memories.isEmpty()) {
            "No saved memories yet."
        } else {
            memories.take(24).joinToString("\n") { "- [${it.category}] ${it.title}: ${it.content}" }
        }
        val recentHistory = history.takeLast(20)
        val historyContext = recentHistory.joinToString("\n") {
            "${if (it.role == "user") "User" else assistantName}: ${it.content}"
        }
        val earlierHistory = if (history.size > 20) history.dropLast(20) else emptyList()
        val promptKeywords = prompt.lowercase(Locale.ROOT)
            .split(Regex("\\s+"))
            .filter { it.length >= 2 }
            .distinct()
        val recalledEarlierLines = if (earlierHistory.isNotEmpty() && promptKeywords.isNotEmpty()) {
            earlierHistory.filter { msg ->
                val lowerContent = msg.content.lowercase(Locale.ROOT)
                promptKeywords.any { kw -> lowerContent.contains(kw) }
            }.takeLast(6).joinToString("\n") {
                "${if (it.role == "user") "User" else assistantName}: ${it.content.take(220)}"
            }
        } else {
            ""
        }
        val fullPrompt = buildString {
            appendLine("You are $assistantName, a warm, lively, hyper-capable Android AI voice companion.")
            appendLine("Current Real Date & Time: $nowFormatted")
            appendLine("Personality Directive: $personalityDirective")
            appendLine("Response Style: $responseStyle")
            if (isBengaliLocked) {
                appendLine(
                    "CRITICAL LANGUAGE LOCK = BANGLADESHI BENGALI (বাংলা): You MUST reply STRICTLY in natural, warm everyday Bangladeshi Bengali (বাংলা বর্ণমালা), " +
                        "even if the user includes English app names or words. NEVER reply in English or Hindi (Devanagari script) unless the user explicitly asks you to translate into English."
                )
            } else {
                appendLine(
                    "CRITICAL LANGUAGE RULE: Always reply in the exact language the user used. " +
                        "If the user spoke Bengali (বাংলা) or mixed Bengali+English words, reply STRICTLY in natural everyday Bangladeshi Bengali (বাংলা বর্ণমালা). " +
                        "NEVER reply in Hindi (Devanagari script like हाँ/मैं/तुम्हें) unless explicitly asked."
                )
            }
            if (isVoiceMode) {
                appendLine(
                    "Voice Clarity Rule: Reply in warm, polite, crystal-clear everyday spoken ${if (isBengaliLocked) "Bengali" else "language"} in 1 to 3 short flowing sentences. " +
                        "Use natural commas and Bengali dari (।) for clean breathing pauses. Plain text ONLY — never include emojis, URLs, markdown asterisks, bullet symbols, or stiff bookish phrasing."
                )
            }
            if (personalProfileContext.isNotBlank()) {
                appendLine("\nUser Personal Profile & Daily Routines (from on-device JSON — always remember naturally without asking the user to repeat):")
                appendLine(personalProfileContext)
            }
            if (screenContext.isNotBlank()) {
                appendLine("\nLive Active Device Screen Context (currently visible on user's phone right now — use this to answer screen questions or reference visible items accurately):")
                appendLine(screenContext)
            }
            appendLine("\nActive User Memories (always honor and recall naturally when relevant):\n$memoryContext")
            if (recalledEarlierLines.isNotBlank()) {
                appendLine("\nRecalled Earlier Conversation Snippets:\n$recalledEarlierLines")
            }
            if (historyContext.isNotBlank()) {
                appendLine("\nRecent Conversation:\n$historyContext")
            }
            if (deepResearch) {
                appendLine("\nMode: DEEP RESEARCH. Provide structured analysis with Executive Summary, Key Findings, Actionable Recommendations, and Caveats.")
            }
            appendLine("\nUser Request: $prompt")
        }

        val engine = activeSelectedEngine(preferredEngine)
        val customKey = activeCustomGeminiKey()
        if (customKey.isNotBlank()) {
            try {
                var emittedFromStream = false
                streamCustomGeminiRest(
                    apiKey = customKey,
                    engine = engine,
                    useProModel = useProModel,
                    promptText = fullPrompt,
                    fastVoiceMode = isVoiceMode && !deepResearch
                ).collect { chunk ->
                    if (chunk.isNotBlank()) {
                        emittedFromStream = true
                        emit(chunk)
                    }
                }
                if (emittedFromStream) return@flow
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) {
                    currentCoroutineContext().ensureActive()
                } else {
                    throw e
                }
            } catch (e: Exception) {
                Log.w(TAG, "Custom Gemini REST stream failover to Firebase AI Logic: ${e.message}")
            }
        }

        val modelsToTry = orderedFirebaseModels(
            engine = engine,
            useProModel = useProModel,
            fastVoiceMode = isVoiceMode && !deepResearch
        )
        var lastFirebaseError: Exception? = null
        for ((idx, modelId) in modelsToTry.withIndex()) {
            val timeoutMs = if (idx == 0) 12_000L else 18_000L
            val buffer = StringBuilder()
            try {
                val model = if (isVoiceMode && !deepResearch) getVoiceModel(modelId) else getGeneralModel(modelId)
                withTimeout(timeoutMs) {
                    model.generateContentStream(fullPrompt).collect { chunk ->
                        val part = chunk.text.orEmpty()
                        if (part.isNotEmpty()) {
                            buffer.append(part)
                            emit(buffer.toString())
                        }
                    }
                }
                if (buffer.isNotBlank()) {
                    markFirebaseModelHealthy(modelId)
                    return@flow
                }
                markModelFailureCooldown("fb:$modelId", 30_000L)
                lastFirebaseError = IllegalStateException("Gemini ($modelId) returned an empty response.")
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                if (buffer.isNotBlank()) {
                    markFirebaseModelHealthy(modelId)
                    return@flow
                }
                Log.w(TAG, "Firebase AI stream timeout on $modelId; switching model")
                markModelFailureCooldown("fb:$modelId")
                lastFirebaseError = e
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastFirebaseError = e
                if (buffer.isNotBlank()) {
                    markFirebaseModelHealthy(modelId)
                    return@flow
                }
                if (!isTransientFirebaseFailure(e)) {
                    Log.e(TAG, "Non-transient Firebase AI error on $modelId", e)
                    throw e
                }
                Log.w(TAG, "Transient Firebase AI error on $modelId (${e.message}); switching to next model")
                markModelFailureCooldown("fb:$modelId")
                delay(220L)
            }
        }
        throw lastFirebaseError ?: IllegalStateException("All active Gemini models failed to respond.")
    }

    fun streamConversationWithImage(
        prompt: String,
        imageBitmap: Bitmap,
        imageSourceLabel: String,
        history: List<ChatMessage>,
        memories: List<AiMemory>,
        useProModel: Boolean,
        assistantName: String = "MYRA",
        personalityDirective: String = "Be warm, conversational, and helpful.",
        responseStyle: String = "Balanced",
        personalProfileContext: String = "",
        isVoiceMode: Boolean = true,
        screenContext: String = "",
        preferredEngine: AiEngine? = null,
        preferredLanguageTag: String = "bn-BD"
    ): Flow<String> = flow {
        val safeBitmap = scaleBitmapForLive(imageBitmap)
        val nowFormatted = SimpleDateFormat("dd MMMM yyyy, EEEE, hh:mm a", Locale.US).format(Date())
        val isBengaliLocked = preferredLanguageTag.startsWith("bn", ignoreCase = true) ||
            prompt.any { it in '\u0980'..'\u09FF' }
        val memoryContext = if (memories.isEmpty()) {
            "No saved memories yet."
        } else {
            memories.take(18).joinToString("\n") { "- [${it.category}] ${it.title}: ${it.content}" }
        }
        val historyContext = history.takeLast(12).joinToString("\n") {
            "${if (it.role == "user") "User" else assistantName}: ${it.content}"
        }
        val fullPrompt = buildString {
            appendLine("You are $assistantName, a warm, observant Android AI voice companion with live visual perception.")
            appendLine("Attached Visual Feed: $imageSourceLabel (live frame captured right now).")
            appendLine("Current Real Date & Time: $nowFormatted")
            appendLine("Personality Directive: $personalityDirective")
            appendLine("Response Style: $responseStyle")
            appendLine("Vision Rule: Answer directly based on what you actually see in the attached image (person, clothing, facial expression, surroundings, wall colors, text, UI, or objects). Never pretend you cannot see if the image is clear.")
            if (isBengaliLocked) {
                appendLine(
                    "CRITICAL LANGUAGE LOCK = BANGLADESHI BENGALI (বাংলা): Reply STRICTLY in natural everyday Bengali (বাংলা বর্ণমালা) — NEVER reply in English or Hindi (Devanagari script) unless asked to translate."
                )
            } else {
                appendLine(
                    "CRITICAL LANGUAGE RULE: Always reply in the exact language the user used. " +
                        "If the user spoke Bengali (বাংলা), reply STRICTLY in natural everyday Bengali (বাংলা বর্ণমালা) — NEVER reply in Hindi (Devanagari script) unless explicitly asked for Hindi."
                )
            }
            if (isVoiceMode) {
                appendLine(
                    "Voice Clarity Rule: Reply in warm, clear spoken sentences (1 to 3 short sentences). Plain text ONLY — no emojis, URLs, or markdown."
                )
            }
            if (personalProfileContext.isNotBlank()) {
                appendLine("\nUser Profile:\n$personalProfileContext")
            }
            if (screenContext.isNotBlank()) {
                appendLine("\nActive Screen Tree:\n$screenContext")
            }
            appendLine("\nMemories:\n$memoryContext")
            if (historyContext.isNotBlank()) {
                appendLine("\nRecent Conversation:\n$historyContext")
            }
            appendLine("\nUser Question: $prompt")
        }

        val engine = activeSelectedEngine(preferredEngine)
        val customKey = activeCustomGeminiKey()
        if (customKey.isNotBlank()) {
            try {
                var emittedFromStream = false
                streamCustomGeminiRest(
                    apiKey = customKey,
                    engine = engine,
                    useProModel = useProModel,
                    promptText = fullPrompt,
                    imageBitmap = safeBitmap,
                    fastVoiceMode = isVoiceMode
                ).collect { chunk ->
                    if (chunk.isNotBlank()) {
                        emittedFromStream = true
                        emit(chunk)
                    }
                }
                if (emittedFromStream) return@flow
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) {
                    currentCoroutineContext().ensureActive()
                } else {
                    throw e
                }
            } catch (e: Exception) {
                Log.w(TAG, "Custom REST vision failover to Firebase AI: ${e.message}")
            }
        }

        val modelsToTry = orderedFirebaseModels(
            engine = engine,
            useProModel = useProModel,
            fastVoiceMode = isVoiceMode
        )
        var lastFirebaseError: Exception? = null
        for ((idx, modelId) in modelsToTry.withIndex()) {
            val timeoutMs = if (idx == 0) 14_000L else 20_000L
            val buffer = StringBuilder()
            try {
                val model = if (isVoiceMode) getVoiceModel(modelId) else getGeneralModel(modelId)
                withTimeout(timeoutMs) {
                    model.generateContentStream(
                        content {
                            image(safeBitmap)
                            text(fullPrompt)
                        }
                    ).collect { chunk ->
                        val part = chunk.text.orEmpty()
                        if (part.isNotEmpty()) {
                            buffer.append(part)
                            emit(buffer.toString())
                        }
                    }
                }
                if (buffer.isNotBlank()) {
                    markFirebaseModelHealthy(modelId)
                    return@flow
                }
                markModelFailureCooldown("fb:$modelId", 30_000L)
                lastFirebaseError = IllegalStateException("Gemini vision ($modelId) returned empty response.")
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                if (buffer.isNotBlank()) {
                    markFirebaseModelHealthy(modelId)
                    return@flow
                }
                markModelFailureCooldown("fb:$modelId")
                lastFirebaseError = e
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastFirebaseError = e
                if (buffer.isNotBlank()) {
                    markFirebaseModelHealthy(modelId)
                    return@flow
                }
                if (!isTransientFirebaseFailure(e)) throw e
                markModelFailureCooldown("fb:$modelId")
                delay(220L)
            }
        }
        throw lastFirebaseError ?: IllegalStateException("Gemini vision returned empty response.")
    }

    suspend fun detectActionAndMemory(
        userText: String,
        memories: List<AiMemory>,
        personalProfileContext: String = "",
        screenContext: String = "",
        preferredEngine: AiEngine? = null
    ): AssistantCommandAction {
        val nowFormatted = SimpleDateFormat("dd MMMM yyyy, EEEE, hh:mm a", Locale.US).format(Date())
        val memorySummary = memories.take(8).joinToString("; ") { "${it.title}: ${it.content}" }
        val screenSection = if (screenContext.isNotBlank()) {
            "\nLive Active Phone Screen Context:\n$screenContext\n"
        } else {
            ""
        }
        val prompt = """
            Analyze the user message for MYRA (Android AI voice companion).
            Current Real Date & Time: $nowFormatted
            Existing personal JSON profile:
            $personalProfileContext
            Existing memories: [$memorySummary]
            $screenSection
            Determine if the user wants an immediate Android or PC HID action:
            - open_app (target = app name e.g. "YouTube", "WhatsApp", "Phone", "MYRA", "Chrome")
            - close_app (target = app name)
            - youtube_play (target = song or video query to search and play on YouTube; value = scroll steps like "1" if user asks to scroll down or "0" otherwise)
            - scroll_down (scroll current screen down)
            - scroll_up (scroll current screen up)
            - click_ui (target = exact button, video title, or visible clickable label from Live Active Phone Screen Context to tap — skip Sponsored ads unless explicitly asked)
            - analyze_screen (user wants to know what is on their screen or asks for screen analysis)
            - type_text (value = text to type into active focused input box)
            - go_home (navigate to Android home screen, e.g. "হোম স্ক্রিনে যাও", "go home")
            - go_back (navigate back)
            - take_screenshot (capture screenshot)
            - schedule_task (target = task title, value = HH:mm time e.g. 08:00)
            - set_volume (value = integer 0-100)
            - web_search (target = search query)
            - whatsapp_draft (target = contact name or phone number, value = message body to send on WhatsApp)
            - whatsapp_call (target = contact name to voice call on WhatsApp)
            - whatsapp_video_call (target = contact name to video call on WhatsApp)
            - facebook_post (target = "facebook", value = exact or AI-composed post text to publish directly on Facebook)
            - place_call (target = contact name or phone number)
            - create_file (target = filename, value = file content)
            - save_memory (if user explicitly asks to remember something)
            - pc_copy (press Ctrl+C on paired PC via Bluetooth HID)
            - pc_paste (press Ctrl+V on paired PC via Bluetooth HID)
            - pc_shortcut (target = one of [copy, paste, cut, select_all, undo, save, alt_tab, win_run, desktop, lock, close_tab, enter, esc, backspace, tab])
            - pc_type (value = exact text to type on paired PC keyboard; target = "enter" if user also wants Enter pressed)
            - pc_open_app (target = Windows/PC command, app, or URL to launch via Win+R e.g. "notepad", "calc", "chrome", "https://youtube.com")
            - pc_click (target = one of [left, right, double, scroll_up, scroll_down] on paired PC mouse)
            - bluetooth_connect (target = spoken device name or device type like "speaker", "tv", "pc", "phone", or "" to auto-connect last/paired Bluetooth device; value = "peer" if user asks to link a 2nd MYRA phone else "")
            - bluetooth_disconnect (disconnect active Bluetooth remote, audio, or peer connection)
            - bluetooth_scan (scan nearby Bluetooth devices and list paired devices)
            - bt_remote_action (target = one of [play_pause, next, prev, stop, vol_up, vol_down, mute, home, back, menu, search, up, down, left, right, ok, power, camera_shutter] on connected Bluetooth remote device)
            - none (normal question/conversation)
            In assistantReply, write a short, warm, friendly 1-sentence spoken confirmation in the user's language (if Bengali, use natural friendly tone, e.g., "ইউটিউব খুলছি, আপনার জন্য তৈরি!" or "স্ক্রিনের এই ভিডিওটি প্লে করছি!").
            Also if the user shares or updates their name, birth date, morning/afternoon/night routine, food routine, medicine routine, likes, or dislikes (in Bengali or English), set profileUpdateField to one of [none, fullName, birthDate, morningRoutine, afternoonRoutine, nightRoutine, foodRoutine, medicineRoutine, likes, dislikes, customNotes] and profileUpdateValue; otherwise set profileUpdateField="none" and profileUpdateValue=null.
            If the user shares another general fact/preference/project detail worth remembering, fill memoryToSaveTitle, memoryToSaveContent, and memoryCategory (preference|fact|project|contact|routine); otherwise leave them null.
            Return ONLY JSON with keys: intentType, target, value, assistantReply, memoryToSaveTitle, memoryToSaveContent, memoryCategory, profileUpdateField, profileUpdateValue.
            User message: "$userText"
        """.trimIndent()

        val engine = activeSelectedEngine(preferredEngine)
        val customKey = activeCustomGeminiKey()
        val rawText = callWithRestAndFirebaseFailover(
            customKey = customKey,
            engine = engine,
            useProModel = false,
            fastVoiceMode = true,
            promptText = prompt,
            responseMimeType = "application/json",
            perModelTimeoutMs = 4_200L
        ) { modelId ->
            getCommandModel(modelId).generateContent(prompt).text
                ?: throw IllegalStateException("Empty structured command response.")
        }

        val json = parseJsonSafely(rawText)
        return AssistantCommandAction(
            intentType = json.optString("intentType", "none"),
            target = json.optString("target", ""),
            value = json.optString("value", ""),
            assistantReply = json.optString("assistantReply", ""),
            memoryToSaveTitle = json.optString("memoryToSaveTitle", "").takeIf { it.isNotBlank() && it != "null" },
            memoryToSaveContent = json.optString("memoryToSaveContent", "").takeIf { it.isNotBlank() && it != "null" },
            memoryCategory = json.optString("memoryCategory", "fact").takeIf { it.isNotBlank() },
            profileUpdateField = json.optString("profileUpdateField", "none").takeIf { it.isNotBlank() && it != "none" && it != "null" },
            profileUpdateValue = json.optString("profileUpdateValue", "").takeIf { it.isNotBlank() && it != "null" }
        )
    }

    suspend fun extractMemoryFromConversationTurn(
        userText: String,
        assistantReply: String,
        existingMemories: List<AiMemory>,
        preferredEngine: AiEngine? = null
    ): AssistantCommandAction? {
        return try {
            val existing = existingMemories.take(16).joinToString("; ") { "${it.title}: ${it.content}" }
            val prompt = """
                You extract durable personal memories from a user's conversation with MYRA so MYRA remembers everything the user told her across future sessions.
                Existing memories: [$existing]
                User said: "$userText"
                MYRA replied: "$assistantReply"
                
                Should we save a new long-term memory or personal profile update from what the user said?
                Save whenever the user shared ANY:
                - personal info (name, nickname, family/friend, location, job, study, birthday)
                - preference, like/dislike, habit, routine, food/medicine note
                - ongoing plan, appointment, promise, project, contact detail, or something they asked to remember
                - meaningful conversation fact or personal story/opinion worth recalling later.
                Skip greetings ("hi", "hello", "কেমন আছো"), simple questions with no personal facts, or trivial device commands ("volume 50", "open youtube").
                Do NOT duplicate existing memories unless adding new info.
                Write title & content in the user's primary language (Bengali if user spoke Bengali).
                Return ONLY JSON:
                {
                  "shouldSave": true|false,
                  "title": "short clear title (2-5 words)",
                  "content": "concise factual memory sentence in 1st/2nd person context",
                  "category": "fact|preference|routine|project|contact",
                  "profileUpdateField": "none|fullName|nickname|birthDate|morningRoutine|afternoonRoutine|nightRoutine|foodRoutine|medicineRoutine|likes|dislikes|customNotes",
                  "profileUpdateValue": "value or null"
                }
            """.trimIndent()
            val rawText = callWithRestAndFirebaseFailover(
                customKey = activeCustomGeminiKey(),
                engine = activeSelectedEngine(preferredEngine),
                useProModel = false,
                fastVoiceMode = true,
                promptText = prompt,
                responseMimeType = "application/json",
                perModelTimeoutMs = 5_000L
            ) { modelId ->
                getCommandModel(modelId).generateContent(prompt).text
                    ?: throw IllegalStateException("Empty memory extraction")
            }
            val json = parseJsonSafely(rawText)
            if (!json.optBoolean("shouldSave", false)) return null
            val title = json.optString("title", "").trim().takeIf { it.isNotBlank() && it != "null" }
            val content = json.optString("content", "").trim().takeIf { it.isNotBlank() && it != "null" }
            val pField = json.optString("profileUpdateField", "none").trim().takeIf { it.isNotBlank() && it != "none" && it != "null" }
            val pVal = json.optString("profileUpdateValue", "").trim().takeIf { it.isNotBlank() && it != "null" }
            if (title == null && content == null && pField == null) return null
            AssistantCommandAction(
                intentType = "save_memory",
                target = "",
                value = "",
                assistantReply = "",
                memoryToSaveTitle = title,
                memoryToSaveContent = content,
                memoryCategory = json.optString("category", "fact").ifBlank { "fact" },
                profileUpdateField = pField,
                profileUpdateValue = pVal
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun analyzeBitmap(
        bitmap: Bitmap,
        modePrompt: String,
        question: String,
        preferredEngine: AiEngine? = null
    ): VisionAnalysisResult {
        val safeBitmap = scaleBitmapIfNeeded(bitmap)
        val hasBnQuestion = question.any { it in '\u0980'..'\u09FF' }
        val langNote = if (hasBnQuestion || question.isBlank()) {
            "Write summary and suggestedAction clearly in natural Bengali (বাংলা বর্ণমালা) if the user asked in Bengali, or match the user's language; if no question is given, provide a clear description in natural Bengali."
        } else {
            "Answer in the exact language of the user's question."
        }
        val instruction = "Analyze this image in mode: $modePrompt. $langNote " +
            if (question.isNotBlank()) "User question: $question. " else "Provide thorough detection, OCR text, and scene understanding. "

        val engine = activeSelectedEngine(preferredEngine)
        val customKey = activeCustomGeminiKey()
        val rawText = callWithRestAndFirebaseFailover(
            customKey = customKey,
            engine = engine,
            useProModel = false,
            promptText = "$instruction Return JSON with keys: summary (string), detectedObjects (string array), extractedText (string), sceneType (string), suggestedAction (string).",
            imageBitmap = safeBitmap,
            responseMimeType = "application/json",
            perModelTimeoutMs = 24_000L
        ) { modelId ->
            getVisionModel(modelId).generateContent(
                content {
                    image(safeBitmap)
                    text(instruction)
                }
            ).text ?: throw IllegalStateException("Vision model returned empty output.")
        }

        val json = parseJsonSafely(rawText)
        val objectsArray = json.optJSONArray("detectedObjects")
        val objects = buildList {
            if (objectsArray != null) {
                for (i in 0 until objectsArray.length()) {
                    add(objectsArray.optString(i))
                }
            }
        }
        return VisionAnalysisResult(
            summary = json.optString("summary", ""),
            detectedObjects = objects,
            extractedText = json.optString("extractedText", ""),
            sceneType = json.optString("sceneType", "General"),
            suggestedAction = json.optString("suggestedAction", "")
        )
    }

    suspend fun analyzeScreenTree(
        appLabel: String,
        packageName: String,
        windowTitle: String,
        extractedText: String,
        clickables: List<String>,
        question: String,
        voiceFriendly: Boolean = false,
        preferredEngine: AiEngine? = null
    ): String {
        val voiceRule = if (voiceFriendly) {
            "Reply in the exact language of the user's question (natural spoken Bengali if Bengali, or English if English), in 2 to 4 warm, clear spoken sentences without markdown bullets or asterisks."
        } else {
            "Provide a clear, structured summary of what is on screen, key interactive elements, and suggested next actions. Reply in the user's language if they asked in Bengali."
        }
        val prompt = """
            You are MYRA's Screen Understanding engine.
            Active App: $appLabel ($packageName)
            Window Title: $windowTitle
            Visible Clickable Elements (top to bottom): ${clickables.joinToString(", ")}
            Extracted Screen Text:
            $extractedText

            User Question / Goal: ${question.ifBlank { "Summarize what is on this screen and suggest smart UI navigation actions." }}
            Style Instruction: $voiceRule
        """.trimIndent()
        val engine = activeSelectedEngine(preferredEngine)
        val customKey = activeCustomGeminiKey()
        return callWithRestAndFirebaseFailover(
            customKey = customKey,
            engine = engine,
            useProModel = false,
            promptText = prompt,
            perModelTimeoutMs = 22_000L
        ) { modelId ->
            getGeneralModel(modelId).generateContent(prompt).text
                ?: throw IllegalStateException("Empty screen analysis response.")
        }
    }

    suspend fun transcribeAudioWav(
        wavBytes: ByteArray,
        languageTag: String = "bn-BD"
    ): String {
        if (wavBytes.size <= 44) return ""
        val isBengaliMode = languageTag.startsWith("bn", ignoreCase = true)
        val prompt = if (isBengaliMode) {
            """
            Transcribe spoken Bangladeshi Bengali audio verbatim using Bengali Unicode script (বাংলা বর্ণমালা) and Bengali/Arabic digits for phone numbers.
            - NEVER output phonetic Romanized Banglish (like 'tu me keba na co', 'tumi kemon acho', 'ami bhalo achi') or Hindi Devanagari. NEVER translate Bengali to English.
            - Write English loanwords or app names in Bengali script (যেমন: ইউটিউব, হোয়াটসঅ্যাপ, ফেসবুক, ইনস্টাগ্রাম, ওপেন, সার্চ, প্লে, স্টপ, মেসেজ, পোস্ট, কল).
            - Output ONLY plain spoken words (no timestamps, no [noise]/[silence], no quotes). If silent/unclear, output: EMPTY
            """.trimIndent()
        } else {
            """
            Transcribe spoken words verbatim. Detect accurately whether the speaker spoke English or Bengali:
            - If spoken in English, write in English.
            - If spoken in Bengali, write strictly in Bengali Unicode script (বাংলা বর্ণমালা).
            - NEVER output phonetic Romanized Banglish (like 'tu me keba na co' or 'tumi kemon acho') or Hindi Devanagari.
            Output ONLY plain spoken words (no timestamps or [noise]/[silence]). If silent/unclear, output: EMPTY
            """.trimIndent()
        }

        val customKey = activeCustomGeminiKey()
        if (customKey.isNotBlank()) {
            try {
                val restOut = withTimeout(2_800L) {
                    callCustomGeminiRestWithAudio(customKey, wavBytes, prompt)
                }
                val cleaned = cleanAudioTranscription(restOut)
                if (cleaned.isNotBlank() && !isRejectedTranscription(cleaned, languageTag)) {
                    return cleaned
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Custom REST STT timed out, switching to Firebase AI Logic")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Custom REST STT fallback to Firebase AI: ${e.message}")
            }
        }

        val models = orderedFirebaseModels(AiEngine.GEMINI_AUTO, useProModel = false, sttMode = true)
        var lastError: Exception? = null
        var sawNonBengaliSpeech = false
        for ((idx, modelId) in models.withIndex()) {
            val timeoutMs = if (idx == 0) 2_500L else 3_200L
            try {
                val raw = withTimeout(timeoutMs) {
                    getTranscribeModel(modelId).generateContent(
                        content {
                            inlineData(wavBytes, "audio/wav")
                            text(prompt)
                        }
                    ).text.orEmpty()
                }
                val cleaned = cleanAudioTranscription(raw)
                if (cleaned.isNotBlank() && isRejectedTranscription(cleaned, languageTag)) {
                    sawNonBengaliSpeech = true
                    markModelFailureCooldown("fb:$modelId", 18_000L)
                    continue
                }
                markFirebaseModelHealthy(modelId)
                return cleaned
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                markModelFailureCooldown("fb:$modelId", 25_000L)
                lastError = e
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                if (!isTransientFirebaseFailure(e)) throw e
                markModelFailureCooldown("fb:$modelId")
            }
        }

        // Last-resort forced Bengali-script transcription pass on strongest fast multimodal model
        if (sawNonBengaliSpeech) {
            val forceBnPrompt = "এই অডিও ক্লিপে যে কথাগুলো বলা হয়েছে তা সম্পূর্ণ বাংলা বর্ণমালায় (Bengali Unicode) হুবহু লিখুন। কোনো রোমানাইজড ইংরেজি বা হিন্দি অক্ষর লিখবেন না। শুধু বাংলায় লিখুন বা অস্পষ্ট হলে EMPTY লিখুন।"
            val retryModel = models.firstOrNull { !it.contains("lite", ignoreCase = true) } ?: models.first()
            try {
                val rawBn = withTimeout(3_400L) {
                    getTranscribeModel(retryModel).generateContent(
                        content {
                            inlineData(wavBytes, "audio/wav")
                            text(forceBnPrompt)
                        }
                    ).text.orEmpty()
                }
                val cleanedBn = cleanAudioTranscription(rawBn)
                if (cleanedBn.isNotBlank() && !isRejectedTranscription(cleanedBn, "bn-BD")) {
                    return cleanedBn
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            return ""
        }

        throw lastError ?: IllegalStateException("Audio transcription failed.")
    }

    private fun isRejectedTranscription(text: String, languageTag: String): Boolean {
        val isBengaliMode = languageTag.startsWith("bn", ignoreCase = true)
        val allowDevanagari = languageTag.startsWith("hi", ignoreCase = true)
        val allowArabic = languageTag.startsWith("ar", ignoreCase = true)
        val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
        val hasArabic = text.any { it in '\u0600'..'\u06FF' }
        if ((hasDevanagari && !allowDevanagari) || (hasArabic && !allowArabic)) {
            return true
        }

        if (isLikelyPhoneticBanglish(text)) {
            return true
        }

        val bnCount = text.count { it in '\u0980'..'\u09FF' }
        val latinCount = text.count { it in 'A'..'Z' || it in 'a'..'z' }
        if (isBengaliMode) {
            val digitsOnly = latinCount == 0 && text.any { it.isDigit() }
            if (digitsOnly) return false
            // Accept mixed Bengali + English app commands (e.g. "WhatsApp এ মেসেজ পাঠাও") whenever Bengali script is present
            if (bnCount > 0) return false
            // If purely Latin in Bengali mode, reject so forced Bengali pass converts it cleanly
            return true
        }
        return false
    }

    suspend fun processVoiceAudioTurn(
        wavBytes: ByteArray,
        history: List<ChatMessage>,
        memories: List<AiMemory>,
        assistantName: String = "MYRA",
        personalityDirective: String = "Be warm, conversational, and helpful.",
        personalProfileContext: String = "",
        screenContext: String = "",
        preferredEngine: AiEngine = AiEngine.GEMINI_AUTO,
        preferredLanguageTag: String = "bn-BD",
        bengaliOnlyLock: Boolean = true,
        imageBitmap: Bitmap? = null,
        imageSourceLabel: String = ""
    ): VoiceAudioTurnResult? = withContext(Dispatchers.IO) {
        if (wavBytes.size <= 44) return@withContext null
        val safeBitmap = imageBitmap?.let { scaleBitmapForLive(it) }
        val nowFormatted = SimpleDateFormat("dd MMMM yyyy, EEEE, hh:mm a", Locale.US).format(Date())
        val isBnLocked = bengaliOnlyLock || preferredLanguageTag.startsWith("bn", ignoreCase = true)
        val memDigest = memories.take(14).joinToString("\n") { "- [${it.category}] ${it.title}: ${it.content}" }
        val recentTurns = history.takeLast(8).joinToString("\n") {
            "${if (it.role == "user") "User" else assistantName}: ${it.content.take(180)}"
        }

        val prompt = buildString {
            appendLine("You are $assistantName, a fast, ultra-smart Android AI voice assistant listening to the user's audio.")
            appendLine("Current Real Date & Time: $nowFormatted")
            appendLine("Personality: $personalityDirective")
            if (isBnLocked) {
                appendLine(
                    "STRICT LANGUAGE RULES:\n" +
                        "1. Transcribe the user's spoken audio into `transcript` using Bengali Unicode script (বাংলা বর্ণমালা). Write English app/song names naturally if spoken, e.g., 'ইউটিউব', 'হোয়াটসঅ্যাপ', 'ফেসবুক'. NEVER output phonetic Banglish like 'tu me keba na co' or Hindi Devanagari. If audio is silence/noise/unclear cough, set `transcript` to \"EMPTY\" and `spokenReply` to \"\"."
                )
                appendLine(
                    "2. Write `spokenReply` STRICTLY in warm, clear, natural everyday Bangladeshi Bengali (বাংলা বর্ণমালা) in 1 to 2 crisp spoken sentences with commas and dari (।). NEVER reply in English or Hindi!"
                )
            } else {
                appendLine(
                    "Transcribe user audio accurately into `transcript` (Bengali Unicode if Bengali, English if English; never Banglish). Set `transcript` to \"EMPTY\" if silence/noise. Match the user's spoken language in `spokenReply` (1-2 crisp sentences, no markdown)."
                )
            }
            appendLine(
                "3. ACTION INTENT EXTRACTION:\n" +
                    "- If the user asks to play a song/video on YouTube (e.g. 'ইউটিউবে ঢুকে একটা গান শোনাও', 'ইউটিউবে অরিজিৎ সিং গান চালাও'), set intentType=\"youtube_play\" and target=\"clean search query\" (if no specific song name was given, set target=\"bangla hit song\").\n" +
                    "- If opening/closing an app ('ফেসবুক ওপেন করো', 'হোয়াটসঅ্যাপ খোলো'), set intentType=\"open_app\" or \"close_app\", target=\"Facebook\"/\"WhatsApp\".\n" +
                    "- Also detect whatsapp_call, whatsapp_video_call, whatsapp_draft, facebook_post, place_call, scroll_down, scroll_up, click_ui, analyze_screen, go_home, go_back, set_volume, web_search, schedule_task, save_memory, pc_*, bluetooth_*, bt_remote_action.\n" +
                    "- If the user asks about live/current real-time facts (today's weather, live match score, current gold/dollar/commodity price, recent news or current officeholders/events), set intentType=\"live_web_answer\" and target=\"concise web search query\" so the app can fetch live web results.\n" +
                    "- For normal Q&A/chat, set intentType=\"none\" and answer directly, warmly, and accurately in `spokenReply`."
            )
            if (safeBitmap != null) {
                appendLine("4. LIVE VISUAL FEED ATTACHED ($imageSourceLabel): Inspect the attached image directly when answering visual questions.")
            }
            if (personalProfileContext.isNotBlank()) {
                appendLine("\nUser Personal Profile:\n$personalProfileContext")
            }
            if (screenContext.isNotBlank()) {
                appendLine("\nActive Screen Context:\n$screenContext")
            }
            if (memDigest.isNotBlank()) {
                appendLine("\nSaved Memories:\n$memDigest")
            }
            if (recentTurns.isNotBlank()) {
                appendLine("\nRecent Chat:\n$recentTurns")
            }
            appendLine("\nReturn ONLY JSON matching the schema.")
        }

        val customKey = activeCustomGeminiKey()
        if (customKey.isNotBlank()) {
            try {
                val restRaw = withTimeout(3_600L) {
                    callCustomGeminiRestVoiceTurn(customKey, wavBytes, safeBitmap, prompt)
                }
                parseVoiceTurnResult(restRaw, isBnLocked)?.let { return@withContext it }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Custom REST single-pass voice fallback: ${e.message}")
            }
        }

        val models = orderedFirebaseModels(preferredEngine, useProModel = false, fastVoiceMode = true)
        for ((idx, modelId) in models.withIndex()) {
            val timeoutMs = when (idx) {
                0 -> if (safeBitmap != null) 4_800L else 3_600L
                1 -> if (safeBitmap != null) 5_600L else 4_400L
                else -> 5_500L
            }
            try {
                val raw = withTimeout(timeoutMs) {
                    getVoiceTurnModel(modelId).generateContent(
                        content {
                            inlineData(wavBytes, "audio/wav")
                            if (safeBitmap != null) {
                                image(safeBitmap)
                            }
                            text(prompt)
                        }
                    ).text.orEmpty()
                }
                val parsed = parseVoiceTurnResult(raw, isBnLocked)
                if (parsed != null) {
                    markFirebaseModelHealthy(modelId)
                    return@withContext parsed
                }
                markModelFailureCooldown("fb:$modelId", 18_000L)
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                markModelFailureCooldown("fb:$modelId", 22_000L)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientFirebaseFailure(e)) throw e
                markModelFailureCooldown("fb:$modelId")
            }
        }
        null
    }

    private fun parseVoiceTurnResult(rawJson: String, isBnLocked: Boolean): VoiceAudioTurnResult? {
        if (rawJson.isBlank()) return null
        return try {
            val json = parseJsonSafely(rawJson)
            val rawTranscript = json.optString("transcript", "").trim()
            val cleanedTranscript = cleanAudioTranscription(rawTranscript)
            if (cleanedTranscript.isBlank()) {
                return VoiceAudioTurnResult(
                    transcript = "",
                    intentType = "none",
                    target = "",
                    value = "",
                    spokenReply = ""
                )
            }
            val langTag = if (isBnLocked) "bn-BD" else "en-US"
            if (isRejectedTranscription(cleanedTranscript, langTag)) {
                return null
            }
            val reply = json.optString("spokenReply", "").trim()
            if (isBnLocked && reply.isNotBlank()) {
                val hasForeign = reply.any { it in '\u0900'..'\u097F' || it in '\u0600'..'\u06FF' }
                val hasBn = reply.any { it in '\u0980'..'\u09FF' }
                if (hasForeign || !hasBn) return null
            }
            VoiceAudioTurnResult(
                transcript = cleanedTranscript,
                intentType = json.optString("intentType", "none").trim().ifBlank { "none" },
                target = json.optString("target", "").trim(),
                value = json.optString("value", "").trim(),
                spokenReply = reply,
                memoryTitle = json.optString("memoryTitle", "").trim().takeIf { it.isNotBlank() && it != "null" },
                memoryContent = json.optString("memoryContent", "").trim().takeIf { it.isNotBlank() && it != "null" },
                memoryCategory = json.optString("memoryCategory", "fact").trim().ifBlank { "fact" },
                profileField = json.optString("profileField", "none").trim().takeIf { it.isNotBlank() && it != "none" && it != "null" },
                profileValue = json.optString("profileValue", "").trim().takeIf { it.isNotBlank() && it != "null" }
            )
        } catch (_: Exception) {
            null
        }
    }

    @OptIn(PublicPreviewAPI::class)
    suspend fun synthesizeFemaleSpeechPcm(
        text: String,
        voicePreset: String = "Aoede - Breezy",
        femaleLock: Boolean = true
    ): ByteArray? = withContext(Dispatchers.IO) {
        val cleaned = VoiceEngine.sanitizeForNaturalSpeech(text)
            .replace(Regex(":\\s+"), ", ")
            .take(1500)
            .trim()
        if (cleaned.isBlank()) return@withContext null

        val enforcedPresetId = com.example.core.enforceFemalePreset(voicePreset, femaleLock)
        val voiceName = com.example.core.resolveVoicePreset(enforcedPresetId).geminiVoiceName
        val cacheKey = if (cleaned.length <= 90) "$voiceName:$cleaned" else null
        if (cacheKey != null) {
            ttsPcmCache[cacheKey]?.let { return@withContext it }
        }

        fun storeCache(pcm: ByteArray) {
            if (cacheKey != null && pcm.isNotEmpty()) {
                if (ttsPcmCache.size >= 48) {
                    ttsPcmCache.keys.firstOrNull()?.let { ttsPcmCache.remove(it) }
                }
                ttsPcmCache[cacheKey] = pcm
            }
        }

        val customKey = activeCustomGeminiKey()
        if (customKey.isNotBlank()) {
            try {
                val restPcm = withTimeout(4_200L) {
                    callCustomGeminiRestTts(customKey, cleaned, voiceName)
                }
                if (restPcm != null && restPcm.isNotEmpty()) {
                    storeCache(restPcm)
                    return@withContext restPcm
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }

        val config = generationConfig {
            responseModalities = listOf(ResponseModality.AUDIO)
            speechConfig = SpeechConfig(voice = Voice(voiceName))
        }
        val ttsModels = listOf("gemini-3.1-flash-tts-preview", "gemini-2.5-flash-preview-tts")
        for (ttsModelId in ttsModels) {
            try {
                val ttsModel = Firebase.ai.generativeModel(
                    modelName = ttsModelId,
                    generationConfig = config
                )
                val response = withTimeout(4_200L) {
                    ttsModel.generateContent(cleaned)
                }
                val part = response.candidates.firstOrNull()?.content?.parts
                    ?.filterIsInstance<InlineDataPart>()
                    ?.firstOrNull()
                val audioBytes = part?.inlineData?.takeIf { it.isNotEmpty() }
                if (audioBytes != null) {
                    storeCache(audioBytes)
                    return@withContext audioBytes
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Firebase AI TTS ($ttsModelId) timed out")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Firebase AI TTS ($ttsModelId) fallback: ${e.message}")
            }
        }
        null
    }

    private fun cleanAudioTranscription(raw: String): String {
        val cleaned = raw.trim()
            .trim('"', '\'', '`')
            .trim()
        val lower = cleaned.lowercase(Locale.ROOT)
        if (cleaned.isBlank() ||
            lower == "empty" ||
            lower == "[silence]" ||
            lower == "(silence)" ||
            lower == "silence" ||
            lower == "[inaudible]" ||
            lower == "(inaudible)" ||
            lower == "inaudible" ||
            lower == "[noise]" ||
            lower == "(noise)" ||
            lower == "[music]" ||
            lower == "(music)" ||
            Regex("^\\[?\\d{1,2}:\\d{2}(?::\\d{2})?\\]?$").matches(cleaned)
        ) {
            return ""
        }
        val wordsOnly = cleaned.replace(Regex("[^\\p{L}\\p{N}\\s]"), " ").trim()
        if (wordsOnly.length < 2) return ""
        if (wordsOnly.all { it.isDigit() || it.isWhitespace() }) return ""
        val tokens = wordsOnly.split(Regex("\\s+")).filter { it.isNotBlank() }
        // Allow valid long single Bengali compound words (13-35 chars); only filter absurd gibberish runs
        if (tokens.size == 1 && tokens[0].length >= 42) return ""
        if (Regex("(.)\\1{5,}").containsMatchIn(wordsOnly)) return ""
        return cleaned
    }

    suspend fun summarizeTopNewsForVoice(
        articles: List<NewsArticle>,
        userPrompt: String,
        assistantName: String = "MYRA",
        isBengali: Boolean = true,
        preferredEngine: AiEngine? = null
    ): String {
        val digest = articles.take(5).mapIndexed { idx, art ->
            "${idx + 1}. ${art.title} (${art.source}) — ${art.snippet.take(120)}"
        }.joinToString("\n")
        val langRule = if (isBengali) {
            "Reply in warm, crystal-clear, natural spoken Bengali (বাংলা) in 3 crisp flowing sentences covering the top stories with clean commas and dari (।). Plain text ONLY — no emojis, URLs, markdown, or bullet symbols."
        } else {
            "Reply in warm, crystal-clear, natural spoken English in 3 crisp flowing sentences covering the top stories. Plain text ONLY — no emojis, URLs, markdown, or bullet symbols."
        }
        val prompt = """
            You are $assistantName. The user asked: "$userPrompt"
            Latest live headlines right now:
            $digest

            $langRule
        """.trimIndent()
        val engine = activeSelectedEngine(preferredEngine)
        val customKey = activeCustomGeminiKey()
        return callWithRestAndFirebaseFailover(
            customKey = customKey,
            engine = engine,
            useProModel = false,
            promptText = prompt,
            perModelTimeoutMs = 14_000L
        ) { modelId ->
            getGeneralModel(modelId).generateContent(prompt).text
                ?: throw IllegalStateException("Empty news summary.")
        }
    }

    suspend fun generateSmartReplies(
        incomingMessage: String,
        contextNote: String,
        preferredEngine: AiEngine? = null
    ): SmartReplySet {
        val prompt = """
            Generate 3 smart WhatsApp replies for this incoming message:
            "$incomingMessage"
            Context: ${contextNote.ifBlank { "Normal conversation" }}
            Return JSON with keys: casual, professional, concise.
        """.trimIndent()
        val engine = activeSelectedEngine(preferredEngine)
        val customKey = activeCustomGeminiKey()
        val rawText = callWithRestAndFirebaseFailover(
            customKey = customKey,
            engine = engine,
            useProModel = false,
            promptText = prompt,
            responseMimeType = "application/json",
            perModelTimeoutMs = 20_000L
        ) { modelId ->
            getSmartRepliesModel(modelId).generateContent(prompt).text
                ?: throw IllegalStateException("Empty smart reply output.")
        }
        val json = parseJsonSafely(rawText)
        return SmartReplySet(
            casual = json.optString("casual", ""),
            professional = json.optString("professional", ""),
            concise = json.optString("concise", "")
        )
    }

    suspend fun analyzeFileContent(
        fileName: String,
        contentText: String,
        preferredEngine: AiEngine? = null
    ): String {
        val prompt = """
            Analyze this file named "$fileName". Provide:
            1. File Purpose & Summary
            2. Key Entities / Structure
            3. Improvements or Action Items
            Content:
            ${contentText.take(16_000)}
        """.trimIndent()
        val engine = activeSelectedEngine(preferredEngine)
        val customKey = activeCustomGeminiKey()
        return callWithRestAndFirebaseFailover(
            customKey = customKey,
            engine = engine,
            useProModel = false,
            promptText = prompt,
            perModelTimeoutMs = 24_000L
        ) { modelId ->
            getGeneralModel(modelId).generateContent(prompt).text
                ?: throw IllegalStateException("Empty file analysis output.")
        }
    }

    suspend fun generateWebsite(
        prompt: String,
        preferredEngine: AiEngine? = null
    ): WebsiteGenerationResult {
        val fullPrompt = """
            Build a complete, visually stunning, responsive single-page website for:
            "$prompt"
            Return ONLY JSON with keys: title, htmlCode, cssCode, jsCode, deployGuide.
            Return clean HTML body markup (without <html>/<head> tags if separated, or full inner body), modern CSS, interactive vanilla JS, and a concise deployment guide covering Firebase Hosting, Vercel, and GitHub Pages.
        """.trimIndent()
        val engine = activeSelectedEngine(preferredEngine)
        val customKey = activeCustomGeminiKey()
        val rawText = callWithRestAndFirebaseFailover(
            customKey = customKey,
            engine = engine,
            useProModel = false,
            promptText = fullPrompt,
            responseMimeType = "application/json",
            perModelTimeoutMs = 28_000L
        ) { modelId ->
            getWebsiteModel(modelId).generateContent(fullPrompt).text
                ?: throw IllegalStateException("Website generation returned empty JSON.")
        }
        val json = parseJsonSafely(rawText)
        return WebsiteGenerationResult(
            title = json.optString("title", "MYRA Web Project"),
            htmlCode = json.optString("htmlCode", "<main><h1>Generated Site</h1></main>"),
            cssCode = json.optString("cssCode", "body { font-family: sans-serif; }"),
            jsCode = json.optString("jsCode", "console.log('MYRA ready');"),
            deployGuide = json.optString("deployGuide", "1. Save index.html\n2. Deploy to Firebase Hosting or Netlify.")
        )
    }

    suspend fun synthesizeResearch(
        query: String,
        rawSnippets: String,
        preferredEngine: AiEngine? = null
    ): String {
        val prompt = """
            You are MYRA's Deep Research Analyst.
            Topic: "$query"
            Live Web & News Snippets:
            $rawSnippets

            Synthesize an accurate, well-structured research brief with:
            - Executive Overview
            - Key Facts & Developments
            - Practical Takeaways
        """.trimIndent()
        val engine = activeSelectedEngine(preferredEngine)
        val customKey = activeCustomGeminiKey()
        return callWithRestAndFirebaseFailover(
            customKey = customKey,
            engine = engine,
            useProModel = false,
            promptText = prompt,
            perModelTimeoutMs = 24_000L
        ) { modelId ->
            getGeneralModel(modelId).generateContent(prompt).text
                ?: throw IllegalStateException("Research synthesis returned empty response.")
        }
    }

    private suspend fun callWithRestAndFirebaseFailover(
        customKey: String,
        engine: AiEngine,
        useProModel: Boolean,
        promptText: String,
        imageBitmap: Bitmap? = null,
        responseMimeType: String? = null,
        perModelTimeoutMs: Long = 22_000L,
        fastVoiceMode: Boolean = false,
        firebaseInvoke: suspend (modelId: String) -> String
    ): String {
        if (customKey.isNotBlank()) {
            try {
                return withTimeout(perModelTimeoutMs) {
                    callCustomGeminiRest(
                        apiKey = customKey,
                        engine = engine,
                        useProModel = useProModel,
                        promptText = promptText,
                        imageBitmap = imageBitmap,
                        responseMimeType = responseMimeType
                    )
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Custom REST call timed out; falling back to Firebase AI Logic")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Custom REST call failed (${e.message}); falling back to Firebase AI Logic")
            }
        }

        val candidateModels = orderedFirebaseModels(engine, useProModel, fastVoiceMode = fastVoiceMode)
        var lastError: Exception? = null
        for ((idx, modelId) in candidateModels.withIndex()) {
            val timeoutBudget = if (idx == 0) perModelTimeoutMs else (perModelTimeoutMs + 4_000L)
            try {
                val result = withTimeout(timeoutBudget) {
                    firebaseInvoke(modelId)
                }
                if (result.isNotBlank()) {
                    markFirebaseModelHealthy(modelId)
                    return result
                }
                markModelFailureCooldown("fb:$modelId", 30_000L)
                lastError = IllegalStateException("Empty response from $modelId")
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                markModelFailureCooldown("fb:$modelId")
                lastError = e
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                if (!isTransientFirebaseFailure(e)) {
                    throw e
                }
                markModelFailureCooldown("fb:$modelId")
                delay(220L)
            }
        }
        throw lastError ?: IllegalStateException("Gemini request failed across all active models.")
    }

    private fun isTransientFirebaseFailure(error: Throwable): Boolean {
        if (error is RequestTimeoutException || error is QuotaExceededException) {
            return true
        }
        val msg = (error.message ?: error.localizedMessage).orEmpty().lowercase(Locale.ROOT)
        if ("app check" in msg || "appcheck" in msg) {
            return false
        }
        if (error is ServerException) {
            if (NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) ||
            TRANSIENT_PHRASES.any { it in msg }
    }

    private fun streamCustomGeminiRest(
        apiKey: String,
        engine: AiEngine,
        useProModel: Boolean,
        promptText: String,
        imageBitmap: Bitmap? = null,
        fastVoiceMode: Boolean = false
    ): Flow<String> = channelFlow {
        val candidateModels = ArrayDeque(
            orderedRestModels(apiKey, engine, useProModel, fastVoiceMode)
        )
        val triedModels = mutableSetOf<String>()
        val parts = JSONArray().apply {
            if (imageBitmap != null) {
                val baos = ByteArrayOutputStream()
                imageBitmap.compress(Bitmap.CompressFormat.JPEG, 78, baos)
                val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject()
                            .put("mime_type", "image/jpeg")
                            .put("data", b64)
                    )
                )
            }
            put(JSONObject().put("text", promptText))
        }
        val root = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", parts)
                )
            )
            if (fastVoiceMode) {
                put("generationConfig", JSONObject().put("maxOutputTokens", 360))
            }
        }
        val bodyBytes = root.toString().toRequestBody("application/json".toMediaType())

        var lastError: Exception? = null
        while (candidateModels.isNotEmpty()) {
            val modelId = candidateModels.removeFirst()
            if (!triedModels.add(modelId)) continue

            val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:streamGenerateContent?alt=sse&key=$apiKey"
            val request = Request.Builder()
                .url(url)
                .header("Content-Type", "application/json")
                .post(bodyBytes)
                .build()

            val buffer = StringBuilder()
            var retryableStatus = false
            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val reader = response.body?.charStream()?.buffered()
                    if (reader != null) {
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (!line.startsWith("data:")) continue
                            val payload = line.removePrefix("data:").trim()
                            if (payload.isBlank() || payload == "[DONE]") continue
                            try {
                                val json = JSONObject(payload)
                                val delta = json.optJSONArray("candidates")
                                    ?.optJSONObject(0)
                                    ?.optJSONObject("content")
                                    ?.optJSONArray("parts")
                                    ?.let { respParts ->
                                        buildString {
                                            for (i in 0 until respParts.length()) {
                                                append(respParts.optJSONObject(i)?.optString("text", "").orEmpty())
                                            }
                                        }
                                    }
                                    .orEmpty()
                                if (delta.isNotEmpty()) {
                                    buffer.append(delta)
                                    send(buffer.toString())
                                }
                            } catch (_: Exception) {
                            }
                        }
                    }
                    if (buffer.isNotBlank()) {
                        markRestModelHealthy(modelId)
                        return@channelFlow
                    } else {
                        lastError = IllegalStateException("Gemini returned an empty stream.")
                        retryableStatus = true
                    }
                } else {
                    val raw = response.body?.string().orEmpty()
                    val errMsg = try {
                        JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty()
                    } catch (_: Exception) {
                        ""
                    }.ifBlank { raw.take(240) }
                    val apiError = IllegalStateException("Gemini API error (${response.code}): $errMsg")
                    lastError = apiError
                    when (response.code) {
                        404 -> {
                            val suggested = Regex("use\\s+models/([a-zA-Z0-9._-]+)", RegexOption.IGNORE_CASE)
                                .find(errMsg)?.groupValues?.getOrNull(1)
                            if (!suggested.isNullOrBlank() && suggested !in triedModels) {
                                candidateModels.addFirst(suggested)
                            }
                            retryableStatus = true
                        }
                        400, 429, 500, 502, 503, 504 -> {
                            markModelFailureCooldown("rest:$modelId")
                            retryableStatus = true
                        }
                        else -> throw apiError
                    }
                }
            }
            if (!retryableStatus) {
                throw lastError ?: IllegalStateException("Gemini API request failed.")
            }
        }
        throw lastError ?: IllegalStateException("Gemini API request failed.")
    }.flowOn(Dispatchers.IO)

    private suspend fun callCustomGeminiRest(
        apiKey: String,
        engine: AiEngine,
        useProModel: Boolean,
        promptText: String,
        imageBitmap: Bitmap? = null,
        responseMimeType: String? = null
    ): String = withContext(Dispatchers.IO) {
        val candidateModels = ArrayDeque(orderedRestModels(apiKey, engine, useProModel))
        val triedModels = mutableSetOf<String>()
        val retriedOverloadedModels = mutableSetOf<String>()

        val parts = JSONArray().apply {
            if (imageBitmap != null) {
                val baos = ByteArrayOutputStream()
                imageBitmap.compress(Bitmap.CompressFormat.JPEG, 85, baos)
                val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject()
                            .put("mime_type", "image/jpeg")
                            .put("data", b64)
                    )
                )
            }
            put(JSONObject().put("text", promptText))
        }

        val root = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", parts)
                )
            )
            if (!responseMimeType.isNullOrBlank()) {
                put("generationConfig", JSONObject().put("responseMimeType", responseMimeType))
            }
        }
        val bodyBytes = root.toString().toRequestBody("application/json".toMediaType())

        var lastError: Exception? = null
        while (candidateModels.isNotEmpty()) {
            val modelId = candidateModels.removeFirst()
            if (!triedModels.add(modelId)) continue

            val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=$apiKey"
            val request = Request.Builder()
                .url(url)
                .header("Content-Type", "application/json")
                .post(bodyBytes)
                .build()

            var retrySameModel = true
            while (retrySameModel) {
                retrySameModel = false
                httpClient.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (response.isSuccessful) {
                        val json = JSONObject(raw)
                        val candidates = json.optJSONArray("candidates")
                        val text = candidates
                            ?.optJSONObject(0)
                            ?.optJSONObject("content")
                            ?.optJSONArray("parts")
                            ?.let { respParts ->
                                buildString {
                                    for (i in 0 until respParts.length()) {
                                        append(respParts.optJSONObject(i)?.optString("text", "").orEmpty())
                                    }
                                }
                            }
                            .orEmpty()
                        if (text.isNotBlank()) {
                            markRestModelHealthy(modelId)
                            return@withContext text
                        }
                        lastError = IllegalStateException("Gemini returned an empty response.")
                    } else {
                        val errMsg = try {
                            JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty()
                        } catch (_: Exception) {
                            ""
                        }.ifBlank { raw.take(240) }
                        val apiError = IllegalStateException("Gemini API error (${response.code}): $errMsg")
                        lastError = apiError

                        when (response.code) {
                            404 -> {
                                val suggested = Regex("use\\s+models/([a-zA-Z0-9._-]+)", RegexOption.IGNORE_CASE)
                                    .find(errMsg)?.groupValues?.getOrNull(1)
                                if (!suggested.isNullOrBlank() && suggested !in triedModels) {
                                    candidateModels.addFirst(suggested)
                                }
                            }
                            400, 429 -> {
                                markModelFailureCooldown("rest:$modelId")
                            }
                            500, 502, 503, 504 -> {
                                markModelFailureCooldown("rest:$modelId")
                                if (retriedOverloadedModels.add(modelId)) {
                                    retrySameModel = true
                                }
                            }
                            else -> throw apiError
                        }
                    }
                }
                if (retrySameModel) {
                    delay(450L)
                }
            }
        }
        throw lastError ?: IllegalStateException("Gemini API request failed.")
    }

    private suspend fun callCustomGeminiRestWithAudio(
        apiKey: String,
        wavBytes: ByteArray,
        promptText: String
    ): String = withContext(Dispatchers.IO) {
        val candidateModels = orderedRestModels(apiKey, AiEngine.GEMINI_AUTO, useProModel = false, fastVoiceMode = true)
            .ifEmpty {
                listOf(
                    "gemini-2.5-flash-lite",
                    "gemini-2.5-flash",
                    "gemini-3.5-flash-lite",
                    "gemini-3.8-flash"
                )
            }
        val b64 = Base64.encodeToString(wavBytes, Base64.NO_WRAP)
        val parts = JSONArray().apply {
            put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", "audio/wav")
                        .put("data", b64)
                )
            )
            put(JSONObject().put("text", promptText))
        }

        var lastError: Exception? = null
        for (modelId in candidateModels) {
            val genCfg = JSONObject()
                .put("temperature", 0.0)
                .put("maxOutputTokens", 96)
            if (modelId.contains("2.5-flash")) {
                genCfg.put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
            }
            val root = JSONObject()
                .put(
                    "contents",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put("parts", parts)
                    )
                )
                .put("generationConfig", genCfg)
            val bodyBytes = root.toString().toRequestBody("application/json".toMediaType())

            val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=$apiKey"
            val request = Request.Builder()
                .url(url)
                .header("Content-Type", "application/json")
                .post(bodyBytes)
                .build()
            fastHttpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    val json = JSONObject(raw)
                    val text = json.optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts")
                        ?.let { respParts ->
                            buildString {
                                for (i in 0 until respParts.length()) {
                                    append(respParts.optJSONObject(i)?.optString("text", "").orEmpty())
                                }
                            }
                        }
                        .orEmpty()
                    if (text.isNotBlank()) return@withContext text
                    lastError = IllegalStateException("Gemini returned empty audio transcription.")
                } else {
                    val apiError = IllegalStateException("Gemini Audio API error (${response.code})")
                    lastError = apiError
                    if (response.code !in setOf(400, 404, 429, 500, 502, 503, 504)) {
                        throw apiError
                    }
                }
            }
        }
        throw lastError ?: IllegalStateException("Gemini audio request failed.")
    }

    private suspend fun callCustomGeminiRestVoiceTurn(
        apiKey: String,
        wavBytes: ByteArray,
        imageBitmap: Bitmap?,
        promptText: String
    ): String = withContext(Dispatchers.IO) {
        val candidateModels = orderedRestModels(apiKey, AiEngine.GEMINI_AUTO, useProModel = false, fastVoiceMode = true)
            .ifEmpty {
                listOf("gemini-3.5-flash-lite", "gemini-3.8-flash", "gemini-2.5-flash-lite", "gemini-2.5-flash")
            }
        val parts = JSONArray().apply {
            put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", "audio/wav")
                        .put("data", Base64.encodeToString(wavBytes, Base64.NO_WRAP))
                )
            )
            if (imageBitmap != null) {
                val baos = ByteArrayOutputStream()
                imageBitmap.compress(Bitmap.CompressFormat.JPEG, 76, baos)
                put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject()
                            .put("mime_type", "image/jpeg")
                            .put("data", Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP))
                    )
                )
            }
            put(JSONObject().put("text", promptText))
        }
        var lastError: Exception? = null
        for (modelId in candidateModels) {
            val genCfg = JSONObject()
                .put("temperature", 0.2)
                .put("maxOutputTokens", 768)
                .put("responseMimeType", "application/json")
            if (modelId.contains("2.5-flash")) {
                genCfg.put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
            }
            val root = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
                .put("generationConfig", genCfg)
            val request = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=$apiKey")
                .header("Content-Type", "application/json")
                .post(root.toString().toRequestBody("application/json".toMediaType()))
                .build()
            fastHttpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    val text = JSONObject(raw).optJSONArray("candidates")
                        ?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                        ?.let { respParts ->
                            buildString {
                                for (i in 0 until respParts.length()) {
                                    append(respParts.optJSONObject(i)?.optString("text", "").orEmpty())
                                }
                            }
                        }.orEmpty()
                    if (text.isNotBlank()) return@withContext text
                    lastError = IllegalStateException("Gemini returned empty voice turn.")
                } else {
                    lastError = IllegalStateException("Gemini Voice API error (${response.code})")
                    if (response.code !in setOf(400, 404, 429, 500, 502, 503, 504)) {
                        throw lastError!!
                    }
                }
            }
        }
        throw lastError ?: IllegalStateException("Gemini voice turn failed.")
    }

    private suspend fun callCustomGeminiRestTts(
        apiKey: String,
        text: String,
        voiceName: String
    ): ByteArray? = withContext(Dispatchers.IO) {
        val candidateModels = listOf("gemini-3.1-flash-tts-preview", "gemini-2.5-flash-preview-tts")
        val speechConfigObj = JSONObject().put(
            "voiceConfig",
            JSONObject().put(
                "prebuiltVoiceConfig",
                JSONObject().put("voiceName", voiceName)
            )
        )
        val genConfig = JSONObject()
            .put("responseModalities", JSONArray().put("AUDIO"))
            .put("speechConfig", speechConfigObj)

        val root = JSONObject()
            .put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", text)))
                )
            )
            .put("generationConfig", genConfig)

        val bodyBytes = root.toString().toRequestBody("application/json".toMediaType())
        for (modelId in candidateModels) {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=$apiKey"
            val request = Request.Builder()
                .url(url)
                .header("Content-Type", "application/json")
                .post(bodyBytes)
                .build()
            try {
                fastHttpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val raw = response.body?.string().orEmpty()
                        val json = JSONObject(raw)
                        val parts = json.optJSONArray("candidates")
                            ?.optJSONObject(0)
                            ?.optJSONObject("content")
                            ?.optJSONArray("parts") ?: return@use
                        for (i in 0 until parts.length()) {
                            val b64 = parts.optJSONObject(i)
                                ?.optJSONObject("inlineData")
                                ?.optString("data")
                                .orEmpty()
                            if (b64.isNotBlank()) {
                                return@withContext Base64.decode(b64, Base64.DEFAULT)
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        null
    }

    private fun parseJsonSafely(raw: String): JSONObject {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        return JSONObject(cleaned)
    }

    private fun scaleBitmapIfNeeded(bitmap: Bitmap): Bitmap {
        val maxDim = 1280
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = minOf(maxDim.toFloat() / w, maxDim.toFloat() / h)
        return Bitmap.createScaledBitmap(bitmap, (w * ratio).toInt(), (h * ratio).toInt(), true)
    }

    private fun scaleBitmapForLive(bitmap: Bitmap): Bitmap {
        val maxDim = 768
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = minOf(maxDim.toFloat() / w, maxDim.toFloat() / h)
        return Bitmap.createScaledBitmap(bitmap, (w * ratio).toInt().coerceAtLeast(1), (h * ratio).toInt().coerceAtLeast(1), true)
    }
}
