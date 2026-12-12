package com.example.service

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Base64
import com.example.data.model.AiMemory
import com.example.data.model.AssistantCommandAction
import com.example.data.model.ChatMessage
import com.example.data.model.NewsArticle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStreamReader
import java.io.StringReader
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class OpenRouterAndWebService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    private val sttClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    private val newsClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    private var groqKeyIndex = 0
    private var mediaPlayer: MediaPlayer? = null

    @Volatile
    var lastGroqModelUsed: String = "llama-3.3-70b-versatile"
        private set

    @Volatile
    var lastOpenRouterModelUsed: String = "google/gemini-2.0-flash-exp:free"
        private set

    private val groqModelsCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<String>>>()
    private val groqCooldownUntilMs = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val openRouterCooldownUntilMs = java.util.concurrent.ConcurrentHashMap<String, Long>()

    companion object {
        private val DEFAULT_GROQ_MODELS = listOf(
            "llama-3.3-70b-versatile",
            "openai/gpt-oss-120b",
            "meta-llama/llama-4-scout-17b-16e-instruct",
            "meta-llama/llama-4-maverick-17b-128e-instruct",
            "qwen/qwen3-32b",
            "openai/gpt-oss-20b",
            "llama-3.1-8b-instant"
        )

        private val GROQ_VISION_MODELS = listOf(
            "meta-llama/llama-4-scout-17b-16e-instruct",
            "meta-llama/llama-4-maverick-17b-128e-instruct"
        )

        private val GROQ_WHISPER_MODELS = listOf(
            "whisper-large-v3-turbo",
            "whisper-large-v3"
        )

        private val FREE_AND_FAST_OPENROUTER_MODELS = listOf(
            "google/gemini-2.0-flash-exp:free",
            "meta-llama/llama-3.3-70b-instruct:free",
            "deepseek/deepseek-chat-v3-0324:free",
            "qwen/qwen-2.5-72b-instruct:free",
            "openai/gpt-4o-mini",
            "openrouter/auto"
        )

        private val OPENROUTER_VISION_MODELS = listOf(
            "google/gemini-2.0-flash-exp:free",
            "meta-llama/llama-3.2-11b-vision-instruct:free",
            "openai/gpt-4o-mini"
        )

        fun parseApiKeys(raw: String): List<String> {
            val sanitized = raw
                .replace(Regex("[\\u200B-\\u200D\\uFEFF]"), "")
                .replace('“', '"')
                .replace('”', '"')
                .replace('‘', '\'')
                .replace('’', '\'')
            return sanitized.split(Regex("[,;\\s]+"))
                .map { token ->
                    token.trim()
                        .trim('"', '\'', '`', '(', ')', '[', ']')
                        .replace(Regex("^(?i)(bearer\\s+|key[:=]|api[_-]?key[:=]|token[:=])"), "")
                        .trim()
                }
                .filter { it.length >= 8 }
                .distinct()
        }
    }

    private fun fetchActiveGroqModels(apiKey: String): List<String> {
        val cacheKey = apiKey.takeLast(12)
        val now = System.currentTimeMillis()
        groqModelsCache[cacheKey]?.let { (ts, list) ->
            if (now - ts < 300_000L && list.isNotEmpty()) return list
        }
        val discovered = try {
            val req = Request.Builder()
                .url("https://api.groq.com/openai/v1/models")
                .header("Authorization", "Bearer $apiKey")
                .header("Accept", "application/json")
                .header("User-Agent", "MYRA-Android/1.0")
                .get()
                .build()
            sttClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) emptyList()
                else {
                    val data = JSONObject(resp.body?.string().orEmpty()).optJSONArray("data")
                    val ids = mutableListOf<String>()
                    if (data != null) {
                        for (i in 0 until data.length()) {
                            val obj = data.optJSONObject(i) ?: continue
                            val active = obj.optBoolean("active", true)
                            val id = obj.optString("id").trim()
                            val lower = id.lowercase(Locale.ROOT)
                            if (active && id.isNotBlank() &&
                                !lower.contains("whisper") &&
                                !lower.contains("guard") &&
                                !lower.contains("safeguard") &&
                                !lower.contains("tts") &&
                                !lower.contains("playai") &&
                                !lower.contains("orpheus")
                            ) {
                                ids.add(id)
                            }
                        }
                    }
                    ids
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
        val merged = if (discovered.isNotEmpty()) {
            val preferredFirst = DEFAULT_GROQ_MODELS.filter { it in discovered }
            val extras = discovered.filter { it !in preferredFirst }
            val ordered = (preferredFirst + extras).distinct()
            groqModelsCache[cacheKey] = now to ordered
            ordered
        } else {
            DEFAULT_GROQ_MODELS
        }
        val healthy = merged.filter { (groqCooldownUntilMs[it] ?: 0L) <= now }
        val cooling = merged.filter { (groqCooldownUntilMs[it] ?: 0L) > now }
        return (healthy + cooling).distinct()
    }

    private fun orderedOpenRouterModels(preferredModel: String): List<String> {
        val cleanPreferred = preferredModel.trim().ifBlank { "google/gemini-2.0-flash-exp:free" }
        val combined = (listOf(cleanPreferred) + FREE_AND_FAST_OPENROUTER_MODELS).distinct()
        val now = System.currentTimeMillis()
        val healthy = combined.filter { (openRouterCooldownUntilMs[it] ?: 0L) <= now }
        val cooling = combined.filter { (openRouterCooldownUntilMs[it] ?: 0L) > now }
        return healthy + cooling
    }

    suspend fun chatCompletion(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userMessage: String,
        history: List<ChatMessage> = emptyList(),
        maxTokens: Int? = null
    ): String = withContext(Dispatchers.IO) {
        val cleanKey = parseApiKeys(apiKey).firstOrNull().orEmpty()
        if (cleanKey.isBlank()) {
            throw IllegalStateException("OpenRouter API key is not configured. Add your key in Settings -> Connections.")
        }
        var lastError: Exception? = null
        val candidates = orderedOpenRouterModels(model)
        for (candidate in candidates) {
            try {
                val reply = postOpenAiCompatible(
                    endpoint = "https://openrouter.ai/api/v1/chat/completions",
                    apiKey = cleanKey,
                    model = candidate,
                    systemPrompt = systemPrompt,
                    userMessage = userMessage,
                    history = history,
                    providerName = "OpenRouter",
                    maxTokens = maxTokens
                )
                lastOpenRouterModelUsed = candidate
                openRouterCooldownUntilMs.remove(candidate)
                return@withContext reply
            } catch (e: Exception) {
                lastError = e
                val msg = e.message.orEmpty()
                if (msg.contains("HTTP 401") || msg.contains("HTTP 403")) {
                    throw e
                }
                if (msg.contains("HTTP 402") ||
                    msg.contains("HTTP 404") ||
                    msg.contains("HTTP 429") ||
                    msg.contains("HTTP 502") ||
                    msg.contains("HTTP 503") ||
                    msg.contains("HTTP 529")
                ) {
                    openRouterCooldownUntilMs[candidate] = System.currentTimeMillis() + 45_000L
                }
            }
        }
        throw lastError ?: IllegalStateException("OpenRouter completion failed.")
    }

    fun streamChatCompletion(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userMessage: String,
        history: List<ChatMessage> = emptyList(),
        maxTokens: Int? = null
    ): Flow<String> = flow {
        val cleanKey = parseApiKeys(apiKey).firstOrNull().orEmpty()
        if (cleanKey.isBlank()) {
            throw IllegalStateException("OpenRouter API key is not configured. Add your key in Settings -> Connections.")
        }
        val messagesArray = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", systemPrompt))
            history.takeLast(18).forEach { msg ->
                val role = if (msg.role == "user") "user" else "assistant"
                val content = msg.content.trim()
                if (content.isNotBlank()) {
                    put(JSONObject().put("role", role).put("content", content))
                }
            }
            put(JSONObject().put("role", "user").put("content", userMessage))
        }

        val candidates = orderedOpenRouterModels(model)
        var lastError: Exception? = null
        for (candidate in candidates) {
            val payloadObj = JSONObject()
                .put("model", candidate)
                .put("messages", messagesArray)
                .put("stream", true)
            if (maxTokens != null) {
                payloadObj.put("max_tokens", maxTokens)
            }
            val request = Request.Builder()
                .url("https://openrouter.ai/api/v1/chat/completions")
                .header("Authorization", "Bearer $cleanKey")
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .header("HTTP-Referer", "https://github.com/masudjoy2446-blip/MYRA-AI-Agent")
                .header("X-Title", "MYRA Mark-XXXIX Android")
                .post(payloadObj.toString().toRequestBody("application/json".toMediaType()))
                .build()

            val buffer = StringBuilder()
            try {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        val rawErr = response.body?.string().orEmpty()
                        val detail = try {
                            JSONObject(rawErr).optJSONObject("error")?.optString("message").orEmpty()
                        } catch (_: Exception) {
                            ""
                        }.ifBlank { rawErr.take(180) }
                        val err = IllegalStateException("OpenRouter HTTP ${response.code}: $detail")
                        lastError = err
                        if (response.code == 401 || response.code == 403) {
                            throw err
                        }
                        openRouterCooldownUntilMs[candidate] = System.currentTimeMillis() + 45_000L
                        return@use
                    }
                    val stream = response.body?.byteStream()
                        ?: throw IllegalStateException("OpenRouter empty stream")
                    BufferedReader(InputStreamReader(stream)).use { reader ->
                        while (true) {
                            val line = reader.readLine() ?: break
                            val trimmed = line.trim()
                            if (!trimmed.startsWith("data:")) continue
                            val dataPayload = trimmed.removePrefix("data:").trim()
                            if (dataPayload == "[DONE]" || dataPayload.isBlank()) {
                                if (dataPayload == "[DONE]") break
                                continue
                            }
                            try {
                                val chunkJson = JSONObject(dataPayload)
                                val deltaObj = chunkJson.optJSONArray("choices")
                                    ?.optJSONObject(0)
                                    ?.optJSONObject("delta")
                                val token = deltaObj?.optString("content", "").orEmpty()
                                if (token.isNotEmpty()) {
                                    buffer.append(token)
                                    emit(buffer.toString())
                                }
                            } catch (_: Exception) {
                            }
                        }
                    }
                }
                if (buffer.isNotBlank()) {
                    lastOpenRouterModelUsed = candidate
                    openRouterCooldownUntilMs.remove(candidate)
                    return@flow
                }
                if (lastError == null) {
                    lastError = IllegalStateException("OpenRouter ($candidate) returned empty stream.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (buffer.isNotBlank()) {
                    lastOpenRouterModelUsed = candidate
                    return@flow
                }
                lastError = e
                val msg = e.message.orEmpty()
                if (msg.contains("HTTP 401") || msg.contains("HTTP 403")) throw e
                openRouterCooldownUntilMs[candidate] = System.currentTimeMillis() + 45_000L
            }
        }
        throw lastError ?: IllegalStateException("OpenRouter streaming failed.")
    }.flowOn(Dispatchers.IO)

    suspend fun openRouterVisionCompletion(
        apiKey: String,
        preferredModel: String,
        systemPrompt: String,
        userMessage: String,
        imageBitmap: Bitmap
    ): String = withContext(Dispatchers.IO) {
        val cleanKey = parseApiKeys(apiKey).firstOrNull().orEmpty()
        if (cleanKey.isBlank()) {
            throw IllegalStateException("OpenRouter API key is not configured.")
        }
        val maxDim = 768
        val w = imageBitmap.width
        val h = imageBitmap.height
        val scaled = if (w <= maxDim && h <= maxDim) {
            imageBitmap
        } else {
            val r = minOf(maxDim.toFloat() / w, maxDim.toFloat() / h)
            Bitmap.createScaledBitmap(imageBitmap, (w * r).toInt().coerceAtLeast(1), (h * r).toInt().coerceAtLeast(1), true)
        }
        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 76, baos)
        val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)

        val userParts = JSONArray().apply {
            put(JSONObject().put("type", "text").put("text", userMessage))
            put(
                JSONObject()
                    .put("type", "image_url")
                    .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$b64"))
            )
        }
        val messagesArray = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", systemPrompt))
            put(JSONObject().put("role", "user").put("content", userParts))
        }
        val candidates = (listOf(preferredModel.trim()).filter {
            it.contains("gemini", ignoreCase = true) || it.contains("gpt-4o", ignoreCase = true) ||
                it.contains("vision", ignoreCase = true) || it.contains("claude-3", ignoreCase = true)
        } + OPENROUTER_VISION_MODELS).distinct()

        var lastError: Exception? = null
        for (visionModel in candidates) {
            val payload = JSONObject()
                .put("model", visionModel)
                .put("messages", messagesArray)
                .put("max_tokens", 320)
                .toString()
            try {
                val request = Request.Builder()
                    .url("https://openrouter.ai/api/v1/chat/completions")
                    .header("Authorization", "Bearer $cleanKey")
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("HTTP-Referer", "https://github.com/masudjoy2446-blip/MYRA-AI-Agent")
                    .header("X-Title", "MYRA Mark-XXXIX Android")
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(request).execute().use { resp ->
                    val bodyStr = resp.body?.string().orEmpty()
                    if (resp.isSuccessful) {
                        val content = JSONObject(bodyStr)
                            .optJSONArray("choices")
                            ?.optJSONObject(0)
                            ?.optJSONObject("message")
                            ?.optString("content", "")
                            .orEmpty()
                        if (content.isNotBlank()) {
                            lastOpenRouterModelUsed = visionModel
                            return@withContext content
                        }
                    } else {
                        lastError = IllegalStateException("OpenRouter Vision HTTP ${resp.code}")
                        if (resp.code == 401 || resp.code == 403) throw lastError!!
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("OpenRouter vision failed.")
    }

    suspend fun detectActionAndMemoryWithOpenRouter(
        apiKey: String,
        preferredModel: String,
        userText: String,
        memories: List<AiMemory>,
        personalProfileContext: String = "",
        screenContext: String = ""
    ): AssistantCommandAction? = withContext(Dispatchers.IO) {
        val cleanKey = parseApiKeys(apiKey).firstOrNull().orEmpty()
        if (cleanKey.isBlank()) return@withContext null
        val nowFormatted = SimpleDateFormat("dd MMMM yyyy, EEEE, hh:mm a", Locale.US).format(Date())
        val memorySummary = memories.take(8).joinToString("; ") { "${it.title}: ${it.content}" }
        val prompt = """
            Analyze the user message for MYRA (Mark-XXXIX-OR Android voice assistant).
            Current Real Date & Time: $nowFormatted
            Personal profile: $personalProfileContext
            Memories: [$memorySummary]
            ${if (screenContext.isNotBlank()) "Live Active Screen:\n$screenContext\n" else ""}
            Supported intentType values:
            none, open_app, close_app, youtube_play, scroll_down, scroll_up, click_ui, analyze_screen, type_text, go_home, go_back, take_screenshot, schedule_task, set_volume, web_search, whatsapp_draft, whatsapp_call, whatsapp_video_call, facebook_post, place_call, create_file, save_memory, pc_copy, pc_paste, pc_shortcut, pc_type, pc_open_app, pc_click, bluetooth_connect, bluetooth_disconnect, bluetooth_scan, bt_remote_action.
            If normal Q&A/chat, use intentType="none".
            Return ONLY valid JSON with keys:
            {"intentType":"...", "target":"...", "value":"...", "assistantReply":"...", "memoryToSaveTitle":null, "memoryToSaveContent":null, "memoryCategory":"fact", "profileUpdateField":"none", "profileUpdateValue":null}
            User message: "$userText"
        """.trimIndent()
        return@withContext try {
            val raw = chatCompletion(
                apiKey = cleanKey,
                model = preferredModel,
                systemPrompt = "You are a strict JSON action extractor. Output ONLY JSON with no markdown.",
                userMessage = prompt,
                history = emptyList(),
                maxTokens = 260
            )
            val cleaned = raw.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val startIdx = cleaned.indexOf('{')
            val endIdx = cleaned.lastIndexOf('}')
            if (startIdx < 0 || endIdx <= startIdx) return@withContext null
            val json = JSONObject(cleaned.substring(startIdx, endIdx + 1))
            AssistantCommandAction(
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
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun testOpenRouterConnection(apiKey: String, preferredModel: String): Result<String> = withContext(Dispatchers.IO) {
        val cleanKey = parseApiKeys(apiKey).firstOrNull().orEmpty()
        if (cleanKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Enter an OpenRouter API key (sk-or-v1-...)."))
        }
        try {
            chatCompletion(
                apiKey = cleanKey,
                model = preferredModel,
                systemPrompt = "Reply concisely.",
                userMessage = "Say OK",
                history = emptyList(),
                maxTokens = 16
            )
            Result.success(lastOpenRouterModelUsed)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun groqChatCompletion(
        commaSeparatedKeys: String,
        systemPrompt: String,
        userMessage: String,
        history: List<ChatMessage> = emptyList(),
        maxTokens: Int? = null
    ): String = withContext(Dispatchers.IO) {
        val keys = parseApiKeys(commaSeparatedKeys)
        if (keys.isEmpty()) {
            throw IllegalStateException("No Groq API key configured. Add a key in Settings -> Connections.")
        }
        var lastError: Exception? = null
        for (attempt in keys.indices) {
            val idx = (groqKeyIndex + attempt) % keys.size
            val key = keys[idx]
            val candidateModels = fetchActiveGroqModels(key)
            for (model in candidateModels) {
                try {
                    val reply = postOpenAiCompatible(
                        endpoint = "https://api.groq.com/openai/v1/chat/completions",
                        apiKey = key,
                        model = model,
                        systemPrompt = systemPrompt,
                        userMessage = userMessage,
                        history = history,
                        providerName = "Groq",
                        maxTokens = maxTokens
                    )
                    groqKeyIndex = (idx + 1) % keys.size
                    lastGroqModelUsed = model
                    groqCooldownUntilMs.remove(model)
                    return@withContext reply
                } catch (e: Exception) {
                    lastError = e
                    val msg = e.message.orEmpty()
                    if (msg.contains("HTTP 401") ||
                        msg.contains("HTTP 403") ||
                        msg.contains("invalid_api_key", ignoreCase = true)
                    ) {
                        break
                    }
                    if (msg.contains("HTTP 429") ||
                        msg.contains("HTTP 404") ||
                        msg.contains("HTTP 503") ||
                        msg.contains("decommissioned", ignoreCase = true)
                    ) {
                        groqCooldownUntilMs[model] = System.currentTimeMillis() + 45_000L
                    }
                }
            }
        }
        throw lastError ?: IllegalStateException("Groq completion failed.")
    }

    suspend fun groqVisionCompletion(
        commaSeparatedKeys: String,
        systemPrompt: String,
        userMessage: String,
        imageBitmap: Bitmap
    ): String = withContext(Dispatchers.IO) {
        val keys = parseApiKeys(commaSeparatedKeys)
        if (keys.isEmpty()) {
            throw IllegalStateException("No Groq API key configured.")
        }
        val maxDim = 768
        val w = imageBitmap.width
        val h = imageBitmap.height
        val scaled = if (w <= maxDim && h <= maxDim) {
            imageBitmap
        } else {
            val r = minOf(maxDim.toFloat() / w, maxDim.toFloat() / h)
            Bitmap.createScaledBitmap(imageBitmap, (w * r).toInt().coerceAtLeast(1), (h * r).toInt().coerceAtLeast(1), true)
        }
        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 78, baos)
        val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)

        val userParts = JSONArray().apply {
            put(JSONObject().put("type", "text").put("text", userMessage))
            put(
                JSONObject()
                    .put("type", "image_url")
                    .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$b64"))
            )
        }
        val messagesArray = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", systemPrompt))
            put(JSONObject().put("role", "user").put("content", userParts))
        }

        var lastError: Exception? = null
        for (attempt in keys.indices) {
            val idx = (groqKeyIndex + attempt) % keys.size
            val key = keys[idx]
            for (visionModel in GROQ_VISION_MODELS) {
                val payload = JSONObject()
                    .put("model", visionModel)
                    .put("messages", messagesArray)
                    .toString()
                try {
                    val request = Request.Builder()
                        .url("https://api.groq.com/openai/v1/chat/completions")
                        .header("Authorization", "Bearer $key")
                        .header("Content-Type", "application/json")
                        .header("Accept", "application/json")
                        .header("User-Agent", "MYRA-Android/1.0")
                        .post(payload.toRequestBody("application/json".toMediaType()))
                        .build()

                    client.newCall(request).execute().use { response ->
                        val bodyStr = response.body?.string().orEmpty()
                        if (response.isSuccessful) {
                            val content = JSONObject(bodyStr)
                                .optJSONArray("choices")
                                ?.optJSONObject(0)
                                ?.optJSONObject("message")
                                ?.optString("content", "")
                                .orEmpty()
                            if (content.isNotBlank()) {
                                groqKeyIndex = (idx + 1) % keys.size
                                lastGroqModelUsed = visionModel
                                return@withContext content
                            }
                        } else {
                            lastError = IllegalStateException("Groq Vision HTTP ${response.code}")
                            if (response.code == 401 || response.code == 403) break
                        }
                    }
                } catch (e: Exception) {
                    lastError = e
                }
            }
        }
        throw lastError ?: IllegalStateException("Groq vision request failed.")
    }

    suspend fun testGroqConnection(commaSeparatedKeys: String): Result<String> = withContext(Dispatchers.IO) {
        val keys = parseApiKeys(commaSeparatedKeys)
        if (keys.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Enter at least one valid Groq API key (gsk_...)."))
        }
        var lastError: Exception? = null
        for (key in keys) {
            val modelsToTry = fetchActiveGroqModels(key)
            for (model in modelsToTry) {
                try {
                    postOpenAiCompatible(
                        endpoint = "https://api.groq.com/openai/v1/chat/completions",
                        apiKey = key,
                        model = model,
                        systemPrompt = "Reply concisely.",
                        userMessage = "Say OK",
                        history = emptyList(),
                        providerName = "Groq",
                        maxTokens = 16
                    )
                    lastGroqModelUsed = model
                    return@withContext Result.success(model)
                } catch (e: Exception) {
                    lastError = e
                    val msg = e.message.orEmpty()
                    if (msg.contains("HTTP 401") ||
                        msg.contains("HTTP 403") ||
                        msg.contains("invalid_api_key", ignoreCase = true)
                    ) {
                        break
                    }
                }
            }
        }
        Result.failure(lastError ?: IllegalStateException("Groq verification failed."))
    }

    private suspend fun postOpenAiCompatible(
        endpoint: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        userMessage: String,
        history: List<ChatMessage> = emptyList(),
        providerName: String,
        maxTokens: Int? = null
    ): String = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            throw IllegalStateException("$providerName API key is not configured. Add your key in Settings -> Connections.")
        }
        val messagesArray = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", systemPrompt))
            history.takeLast(20).forEach { msg ->
                val role = if (msg.role == "user") "user" else "assistant"
                val content = msg.content.trim()
                if (content.isNotBlank()) {
                    put(JSONObject().put("role", role).put("content", content))
                }
            }
            put(JSONObject().put("role", "user").put("content", userMessage))
        }
        val payloadObj = JSONObject()
            .put("model", model)
            .put("messages", messagesArray)
        if (maxTokens != null) {
            payloadObj.put("max_tokens", maxTokens)
        }
        val payload = payloadObj.toString()

        val requestBuilder = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer $cleanKey")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .header("User-Agent", "MYRA-Android/1.0")
        if (providerName == "OpenRouter") {
            requestBuilder.header("X-Title", "MYRA Android Assistant")
        }

        client.newCall(requestBuilder.post(payload.toRequestBody("application/json".toMediaType())).build())
            .execute()
            .use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val parsedMsg = try {
                        JSONObject(bodyStr).optJSONObject("error")?.optString("message").orEmpty()
                    } catch (_: Exception) {
                        ""
                    }
                    val detail = parsedMsg.ifBlank {
                        bodyStr.replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ").trim().take(200)
                    }
                    throw IllegalStateException("$providerName HTTP ${response.code}: $detail")
                }
                val json = JSONObject(bodyStr)
                val choices = json.optJSONArray("choices")
                    ?: throw IllegalStateException("$providerName returned no choices.")
                val msgObj = choices.getJSONObject(0).getJSONObject("message")
                val content = msgObj.optString("content", "").ifBlank {
                    msgObj.optString("reasoning", "")
                }
                if (content.isBlank()) throw IllegalStateException("$providerName returned empty text.")
                content
            }
    }

    suspend fun groqTranscribeWav(
        commaSeparatedKeys: String,
        wavBytes: ByteArray,
        languageTag: String = "bn-BD"
    ): String? = withContext(Dispatchers.IO) {
        val keys = parseApiKeys(commaSeparatedKeys)
        if (keys.isEmpty() || wavBytes.size <= 44) return@withContext null

        val langPrefix = languageTag.substringBefore("-").lowercase(Locale.ROOT)
        val promptHint = if (langPrefix == "en") {
            "Clear spoken English or Bengali words. Never write Romanized Banglish."
        } else {
            "স্বাভাবিক বাংলাদেশি বাংলা কথোপকথন। তুমি কেমন আছো, কী খবর, ইউটিউব খোলো, ফেসবুকে পোস্ট করো, হোয়াটসঅ্যাপে মেসেজ পাঠাও।"
        }

        val maxKeyTries = minOf(keys.size, 2)
        for (attempt in 0 until maxKeyTries) {
            val idx = (groqKeyIndex + attempt) % keys.size
            val key = keys[idx]
            val whisperModel = GROQ_WHISPER_MODELS.first()
            try {
                val bodyBuilder = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart(
                        "file",
                        "speech.wav",
                        wavBytes.toRequestBody("audio/wav".toMediaType())
                    )
                    .addFormDataPart("model", whisperModel)
                    .addFormDataPart("response_format", "verbose_json")
                    .addFormDataPart("temperature", "0")
                    .addFormDataPart("prompt", promptHint)
                if (langPrefix.isNotBlank()) {
                    bodyBuilder.addFormDataPart("language", langPrefix)
                }
                val body = bodyBuilder.build()

                val request = Request.Builder()
                    .url("https://api.groq.com/openai/v1/audio/transcriptions")
                    .header("Authorization", "Bearer $key")
                    .header("User-Agent", "MYRA-Android/1.0")
                    .post(body)
                    .build()

                sttClient.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        if (response.code == 401 || response.code == 403 || response.code == 429) {
                            return@use
                        }
                        return@withContext null
                    }
                    groqKeyIndex = (idx + 1) % keys.size
                    val json = JSONObject(raw)
                    val text = json.optString("text", "").trim()
                    if (text.isBlank()) return@withContext ""

                    val segments = json.optJSONArray("segments")
                    var avgNoSpeech = 0.0
                    var avgLogProb = 0.0
                    var maxCompression = 0.0
                    if (segments != null && segments.length() > 0) {
                        var sumNoSpeech = 0.0
                        var sumLogProb = 0.0
                        for (i in 0 until segments.length()) {
                            val seg = segments.optJSONObject(i) ?: continue
                            sumNoSpeech += seg.optDouble("no_speech_prob", 0.0)
                            sumLogProb += seg.optDouble("avg_logprob", -0.3)
                            val cr = seg.optDouble("compression_ratio", 1.0)
                            if (cr > maxCompression) maxCompression = cr
                        }
                        avgNoSpeech = sumNoSpeech / segments.length()
                        avgLogProb = sumLogProb / segments.length()
                    }
                    if ((avgNoSpeech > 0.62 && avgLogProb < -1.15) || maxCompression > 2.5) {
                        return@withContext ""
                    }

                    val lower = text.lowercase(Locale.ROOT).trim('.', '!', '?', ' ', ',', '।')
                    val commonSilentHallucinations = setOf(
                        "thanks for watching",
                        "thank you for watching",
                        "subtitles by",
                        "mbc",
                        "[music]",
                        "(music)",
                        "silence",
                        "natural bengali and english speech",
                        "natural english and bengali speech",
                        "clear spoken english or bengali words. never write romanized banglish",
                        "স্বাভাবিক বাংলা এবং ইংরেজি কথোপকথন",
                        "স্বাভাবিক বাংলাদেশি বাংলা কথোপকথন",
                        "বাংলা কথা",
                        "আপনাকে ধন্যবাদ",
                        "সবাইকে ধন্যবাদ",
                        "সাবস্ক্রাইব"
                    )
                    if (lower in commonSilentHallucinations ||
                        (avgNoSpeech > 0.45 && (lower == "thank you" || lower == "you" || lower == "bye" || lower == "ধন্যবাদ")) ||
                        isLikelyGarbageTranscript(text)
                    ) {
                        return@withContext ""
                    }
                    val hasForeignScript = text.any { it in '\u0900'..'\u097F' || it in '\u0600'..'\u06FF' }
                    if (hasForeignScript && langPrefix != "hi" && langPrefix != "ar") {
                        return@withContext null
                    }
                    if (GeminiAiService.isLikelyPhoneticBanglish(text)) {
                        return@withContext null
                    }
                    if (langPrefix == "bn") {
                        val bnCount = text.count { it in '\u0980'..'\u09FF' }
                        val digitsOnly = text.none { it in 'A'..'Z' || it in 'a'..'z' } && text.any { it.isDigit() }
                        if (bnCount == 0 && !digitsOnly) {
                            return@withContext null
                        }
                    }
                    return@withContext text
                }
            } catch (_: Exception) {
            }
        }
        null
    }

    private fun isLikelyGarbageTranscript(text: String): Boolean {
        val trimmed = text.trim()
        if (Regex("^\\[?\\d{1,2}:\\d{2}(?::\\d{2})?\\]?$").matches(trimmed)) return true
        val cleaned = trimmed.replace(Regex("[^\\p{L}\\p{N}\\s]"), " ").trim()
        if (cleaned.length < 2) return true
        if (cleaned.all { it.isDigit() || it.isWhitespace() }) return true
        val tokens = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.size == 1 && tokens[0].length >= 42) return true
        if (Regex("(.)\\1{5,}").containsMatchIn(cleaned)) return true
        if (tokens.size >= 4 && tokens.distinct().size == 1) return true
        return false
    }

    fun stopElevenLabsPlayback() {
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
    }

    suspend fun speakWithElevenLabs(
        context: Context,
        apiKey: String,
        text: String,
        voicePreset: String = "Aoede - Breezy",
        onPlaybackFinished: (() -> Unit)? = null
    ): Boolean = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() || text.isBlank()) return@withContext false
        val cleaned = VoiceEngine.sanitizeForNaturalSpeech(text).take(1000)
        if (cleaned.isBlank()) return@withContext false
        val voiceId = com.example.core.resolveVoicePreset(voicePreset).elevenLabsVoiceId
        val payload = JSONObject()
            .put("text", cleaned)
            .put("model_id", "eleven_multilingual_v2")
            .put(
                "voice_settings",
                JSONObject()
                    .put("stability", 0.55)
                    .put("similarity_boost", 0.78)
                    .put("style", 0.32)
                    .put("use_speaker_boost", true)
            )
            .toString()
        val request = Request.Builder()
            .url("https://api.elevenlabs.io/v1/text-to-speech/$voiceId")
            .header("xi-api-key", apiKey.trim())
            .header("Content-Type", "application/json")
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@withContext false
            val bytes = response.body?.bytes() ?: return@withContext false
            val outFile = File(context.cacheDir, "eleven_tts.mp3")
            outFile.writeBytes(bytes)
            withContext(Dispatchers.Main) {
                stopElevenLabsPlayback()
                mediaPlayer = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    setDataSource(outFile.absolutePath)
                    setOnCompletionListener {
                        onPlaybackFinished?.invoke()
                    }
                    setOnErrorListener { _, _, _ ->
                        onPlaybackFinished?.invoke()
                        true
                    }
                    prepare()
                    start()
                }
            }
            true
        }
    }

    suspend fun searchLiveNewsAndInfo(query: String): List<NewsArticle> = withContext(Dispatchers.IO) {
        val articles = mutableListOf<NewsArticle>()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")

        try {
            val wikiReq = Request.Builder()
                .url("https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encoded&format=json&srlimit=3")
                .header("User-Agent", "MYRA-Android/1.0")
                .build()
            client.newCall(wikiReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val json = JSONObject(resp.body?.string().orEmpty())
                    val results = json.optJSONObject("query")?.optJSONArray("search")
                    if (results != null) {
                        for (i in 0 until results.length()) {
                            val item = results.getJSONObject(i)
                            val title = item.optString("title")
                            val rawSnippet = item.optString("snippet").replace(Regex("<[^>]*>"), "")
                            val slug = URLEncoder.encode(title.replace(" ", "_"), "UTF-8")
                            articles.add(
                                NewsArticle(
                                    title = title,
                                    source = "Wikipedia",
                                    url = "https://en.wikipedia.org/wiki/$slug",
                                    snippet = rawSnippet
                                )
                            )
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }

        try {
            val hnReq = Request.Builder()
                .url("https://hn.algolia.com/api/v1/search?query=$encoded&tags=story&hitsPerPage=5")
                .build()
            client.newCall(hnReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val json = JSONObject(resp.body?.string().orEmpty())
                    val hits = json.optJSONArray("hits")
                    if (hits != null) {
                        for (i in 0 until hits.length()) {
                            val hit = hits.getJSONObject(i)
                            val title = hit.optString("title").ifBlank { continue }
                            val url = hit.optString("url").ifBlank {
                                "https://news.ycombinator.com/item?id=${hit.optString("objectID")}"
                            }
                            val author = hit.optString("author", "community")
                            val points = hit.optInt("points", 0)
                            articles.add(
                                NewsArticle(
                                    title = title,
                                    source = "Tech News • $points pts • @$author",
                                    url = url,
                                    snippet = hit.optString("story_text").replace(Regex("<[^>]*>"), "").take(180)
                                        .ifBlank { "Discussion & article link ($url)" }
                                )
                            )
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }

        articles
    }

    suspend fun fetchTopNewsFast(rawTopic: String): List<NewsArticle> = withContext(Dispatchers.IO) {
        val cleanTopic = rawTopic.trim().ifBlank { "AI technology news today" }
        val encoded = URLEncoder.encode(cleanTopic, "UTF-8")

        coroutineScope {
            val rssDeferred = async {
                fetchGoogleNewsRss(encoded)
            }
            val hnDeferred = async {
                fetchHackerNewsStories(encoded)
            }
            val rss = rssDeferred.await()
            val hn = hnDeferred.await()
            (rss.take(4) + hn.take(3))
                .distinctBy { it.title.lowercase(Locale.ROOT) }
                .take(6)
        }
    }

    private fun fetchGoogleNewsRss(encodedQuery: String): List<NewsArticle> {
        val out = mutableListOf<NewsArticle>()
        try {
            val req = Request.Builder()
                .url("https://news.google.com/rss/search?q=$encodedQuery&hl=en-US&gl=US&ceid=US:en")
                .header("User-Agent", "MYRA-Android/1.0")
                .build()
            newsClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return out
                val xml = resp.body?.string().orEmpty()
                if (xml.isBlank()) return out
                val parser = XmlPullParserFactory.newInstance().newPullParser()
                parser.setInput(StringReader(xml))
                var insideItem = false
                var title = ""
                var link = ""
                var source = ""
                var description = ""
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT && out.size < 5) {
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            when (parser.name) {
                                "item" -> {
                                    insideItem = true
                                    title = ""
                                    link = ""
                                    source = ""
                                    description = ""
                                }
                                "title" -> if (insideItem) title = parser.nextText().trim()
                                "link" -> if (insideItem) link = parser.nextText().trim()
                                "source" -> if (insideItem) source = parser.nextText().trim()
                                "description" -> if (insideItem) description = parser.nextText()
                                    .replace(Regex("<[^>]*>"), " ")
                                    .replace(Regex("\\s+"), " ")
                                    .trim()
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            if (parser.name == "item" && insideItem) {
                                insideItem = false
                                if (title.isNotBlank() && link.isNotBlank()) {
                                    out.add(
                                        NewsArticle(
                                            title = title,
                                            source = source.ifBlank { "Google News" },
                                            url = link,
                                            snippet = description.ifBlank { title }.take(200)
                                        )
                                    )
                                }
                            }
                        }
                    }
                    event = parser.next()
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun fetchHackerNewsStories(encodedQuery: String): List<NewsArticle> {
        val out = mutableListOf<NewsArticle>()
        try {
            val req = Request.Builder()
                .url("https://hn.algolia.com/api/v1/search_by_date?query=$encodedQuery&tags=story&hitsPerPage=4")
                .build()
            newsClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return out
                val hits = JSONObject(resp.body?.string().orEmpty()).optJSONArray("hits") ?: return out
                for (i in 0 until hits.length()) {
                    val hit = hits.getJSONObject(i)
                    val title = hit.optString("title").ifBlank { continue }
                    val url = hit.optString("url").ifBlank {
                        "https://news.ycombinator.com/item?id=${hit.optString("objectID")}"
                    }
                    val points = hit.optInt("points", 0)
                    val author = hit.optString("author", "tech")
                    out.add(
                        NewsArticle(
                            title = title,
                            source = "HN • $points pts • @$author",
                            url = url,
                            snippet = hit.optString("story_text").replace(Regex("<[^>]*>"), " ").trim()
                                .ifBlank { "Latest story link ($url)" }.take(180)
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    /**
     * Fast live web grounding helper (~1.4s budget) inspired by Mark-XXXIX-OR's autonomous web lookup
     * so voice & chat answers about live facts, news, weather, or events stay accurate and grounded.
     */
    suspend fun fetchLiveGroundContext(query: String): String = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext ""
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val snippets = withTimeoutOrNull(1_500L) {
            coroutineScope {
                val ddgDeferred = async { fetchDuckDuckGoInstant(encoded) }
                val newsDeferred = async { fetchGoogleNewsRss(encoded) }
                val ddg = ddgDeferred.await()
                val news = newsDeferred.await()
                buildString {
                    if (ddg.isNotBlank()) {
                        appendLine("Instant Web Fact: $ddg")
                    }
                    if (news.isNotEmpty()) {
                        appendLine("Live Headlines:")
                        news.take(3).forEach { art ->
                            appendLine("- ${art.title} (${art.source})")
                        }
                    }
                }.trim()
            }
        }
        snippets.orEmpty()
    }

    private fun fetchDuckDuckGoInstant(encodedQuery: String): String {
        return try {
            val req = Request.Builder()
                .url("https://api.duckduckgo.com/?q=$encodedQuery&format=json&no_html=1&skip_disambig=1")
                .header("User-Agent", "MYRA-Android/1.0")
                .build()
            newsClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return ""
                val json = JSONObject(resp.body?.string().orEmpty())
                val abstractText = json.optString("AbstractText", "").trim()
                val answer = json.optString("Answer", "").trim()
                val heading = json.optString("Heading", "").trim()
                when {
                    answer.isNotBlank() -> answer
                    abstractText.isNotBlank() -> if (heading.isNotBlank()) "$heading: $abstractText" else abstractText
                    else -> {
                        val rel = json.optJSONArray("RelatedTopics")
                        val firstTopic = rel?.optJSONObject(0)?.optString("Text", "")?.trim().orEmpty()
                        firstTopic
                    }
                }.take(360)
            }
        } catch (_: Exception) {
            ""
        }
    }
}
