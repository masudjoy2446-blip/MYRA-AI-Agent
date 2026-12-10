package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.core.MyraPreferences
import com.example.core.OperationType
import com.example.core.PersonalProfileJson
import com.example.core.RESPONSE_STYLE_OPTIONS
import com.example.core.handleFirestoreError
import com.example.data.model.AiMemory
import com.example.data.model.AssistantConfigVault
import com.example.data.model.AutomationWorkflow
import com.example.data.model.ChatMessage
import com.example.data.model.GeneratedWebsite
import com.example.data.model.PersonalProfileVault
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class MyraFirestoreRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireMatchingUserId(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        check(uid == expectedUserId) { "Authenticated user changed; refusing cross-user operation." }
        return uid
    }

    suspend fun ensureUserProfile(
        userId: String,
        displayName: String,
        email: String?,
        preferredModel: String = "gemini-3.8-flash"
    ): Result<Unit> {
        val docPath = "users/$userId"
        return try {
            val uid = requireMatchingUserId(userId)
            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            val safeName = displayName.trim().ifBlank { "MYRA Explorer" }.take(100)
            val safeModel = preferredModel.trim().ifBlank { "gemini-3.8-flash" }.take(80)
            if (!existing.exists()) {
                val payload = buildMap<String, Any> {
                    put("userId", uid)
                    put("displayName", safeName)
                    if (!email.isNullOrBlank()) {
                        put("email", email.trim().take(200))
                    }
                    put("preferredModel", safeModel)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.set(payload).await()
            } else {
                val updates = buildMap<String, Any> {
                    put("displayName", safeName)
                    if (!email.isNullOrBlank()) {
                        put("email", email.trim().take(200))
                    }
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    // --- Messages ---
    fun observeMessages(userId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireMatchingUserId(userId)
        val path = "users/$uid/messages"
        emitAll(
            db.collection("users").document(uid).collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addMessage(
        userId: String,
        role: String,
        content: String,
        mode: String,
        modelUsed: String
    ): Result<Unit> {
        var docPath = "users/$userId/messages"
        return try {
            val uid = requireMatchingUserId(userId)
            val safeRole = if (role == "assistant") "assistant" else "user"
            val safeContent = content.trim().take(20000)
            require(safeContent.isNotEmpty()) { "Message content cannot be blank." }
            val validModes = setOf("chat", "voice", "research", "vision", "screen", "openrouter")
            val safeMode = if (mode in validModes) mode else "chat"
            val safeModel = modelUsed.trim().ifBlank { "gemini-3.8-flash" }.take(80)

            val docRef = db.collection("users").document(uid).collection("messages").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "role" to safeRole,
                "content" to safeContent,
                "mode" to safeMode,
                "modelUsed" to safeModel,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearConversation(userId: String, messageIds: List<String>): Result<Unit> {
        val path = "users/$userId/messages"
        return try {
            val uid = requireMatchingUserId(userId)
            val batch = db.batch()
            messageIds.take(400).forEach { id ->
                if (id.isNotBlank()) {
                    batch.delete(db.collection("users").document(uid).collection("messages").document(id))
                }
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- AI Memory System ---
    fun observeMemories(userId: String): Flow<List<AiMemory>> = flow {
        val uid = requireMatchingUserId(userId)
        val path = "users/$uid/memories"
        emitAll(
            db.collection("users").document(uid).collection("memories")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(AiMemory::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addMemory(
        userId: String,
        title: String,
        content: String,
        category: String,
        pinned: Boolean = true
    ): Result<Unit> {
        var docPath = "users/$userId/memories"
        return try {
            val uid = requireMatchingUserId(userId)
            val safeTitle = title.trim().take(120)
            val safeContent = content.trim().take(2000)
            require(safeTitle.isNotEmpty() && safeContent.isNotEmpty()) { "Memory title and content are required." }
            val validCategories = setOf("preference", "fact", "project", "contact", "routine")
            val safeCategory = if (category in validCategories) category else "fact"

            val docRef = db.collection("users").document(uid).collection("memories").document()
            docPath = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "title" to safeTitle,
                    "content" to safeContent,
                    "category" to safeCategory,
                    "pinned" to pinned,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleMemoryPinned(userId: String, memoryId: String, pinned: Boolean): Result<Unit> {
        val docPath = "users/$userId/memories/$memoryId"
        return try {
            val uid = requireMatchingUserId(userId)
            require(memoryId.isNotBlank()) { "Memory ID required." }
            db.collection("users").document(uid).collection("memories").document(memoryId)
                .update(
                    mapOf(
                        "pinned" to pinned,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteMemory(userId: String, memoryId: String): Result<Unit> {
        val docPath = "users/$userId/memories/$memoryId"
        return try {
            val uid = requireMatchingUserId(userId)
            require(memoryId.isNotBlank()) { "Memory ID required." }
            db.collection("users").document(uid).collection("memories").document(memoryId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- Automation Workflows ---
    fun observeWorkflows(userId: String): Flow<List<AutomationWorkflow>> = flow {
        val uid = requireMatchingUserId(userId)
        val path = "users/$uid/workflows"
        emitAll(
            db.collection("users").document(uid).collection("workflows")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(AutomationWorkflow::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addWorkflow(
        userId: String,
        name: String,
        triggerType: String,
        voicePhrase: String,
        scheduleTime: String,
        actionType: String,
        actionParam: String
    ): Result<Unit> {
        var docPath = "users/$userId/workflows"
        return try {
            val uid = requireMatchingUserId(userId)
            val safeName = name.trim().take(100)
            require(safeName.isNotEmpty()) { "Workflow name is required." }
            val safeTrigger = if (triggerType in setOf("manual", "voice", "scheduled")) triggerType else "manual"
            val safeAction = if (actionType in setOf(
                    "open_app", "close_app", "youtube_play",
                    "set_volume", "ai_briefing", "web_search", "whatsapp_draft"
                )
            ) {
                actionType
            } else {
                "ai_briefing"
            }
            val docRef = db.collection("users").document(uid).collection("workflows").document()
            docPath = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "name" to safeName,
                    "triggerType" to safeTrigger,
                    "voicePhrase" to voicePhrase.trim().take(120),
                    "scheduleTime" to scheduleTime.trim().take(30),
                    "actionType" to safeAction,
                    "actionParam" to actionParam.trim().take(500),
                    "enabled" to true,
                    "runCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun incrementWorkflowRunCount(userId: String, workflowId: String): Result<Unit> {
        val docPath = "users/$userId/workflows/$workflowId"
        return try {
            val uid = requireMatchingUserId(userId)
            require(workflowId.isNotBlank()) { "Workflow ID required." }
            db.collection("users").document(uid).collection("workflows").document(workflowId)
                .update(
                    mapOf(
                        "runCount" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleWorkflowEnabled(userId: String, workflowId: String, enabled: Boolean): Result<Unit> {
        val docPath = "users/$userId/workflows/$workflowId"
        return try {
            val uid = requireMatchingUserId(userId)
            require(workflowId.isNotBlank()) { "Workflow ID required." }
            db.collection("users").document(uid).collection("workflows").document(workflowId)
                .update(
                    mapOf(
                        "enabled" to enabled,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteWorkflow(userId: String, workflowId: String): Result<Unit> {
        val docPath = "users/$userId/workflows/$workflowId"
        return try {
            val uid = requireMatchingUserId(userId)
            require(workflowId.isNotBlank()) { "Workflow ID required." }
            db.collection("users").document(uid).collection("workflows").document(workflowId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- Generated Websites ---
    fun observeWebsites(userId: String): Flow<List<GeneratedWebsite>> = flow {
        val uid = requireMatchingUserId(userId)
        val path = "users/$uid/websites"
        emitAll(
            db.collection("users").document(uid).collection("websites")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(GeneratedWebsite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveWebsite(
        userId: String,
        title: String,
        prompt: String,
        htmlCode: String,
        cssCode: String,
        jsCode: String,
        deployGuide: String
    ): Result<Unit> {
        var docPath = "users/$userId/websites"
        return try {
            val uid = requireMatchingUserId(userId)
            val safeTitle = title.trim().ifBlank { "Untitled Site" }.take(120)
            val safePrompt = prompt.trim().ifBlank { "Generated site" }.take(2000)
            val safeHtml = htmlCode.trim().ifBlank { "<main><h1>Site</h1></main>" }.take(100000)
            val docRef = db.collection("users").document(uid).collection("websites").document()
            docPath = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "title" to safeTitle,
                    "prompt" to safePrompt,
                    "htmlCode" to safeHtml,
                    "cssCode" to cssCode.take(50000),
                    "jsCode" to jsCode.take(50000),
                    "deployGuide" to deployGuide.take(10000),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteWebsite(userId: String, siteId: String): Result<Unit> {
        val docPath = "users/$userId/websites/$siteId"
        return try {
            val uid = requireMatchingUserId(userId)
            require(siteId.isNotBlank()) { "Website ID required." }
            db.collection("users").document(uid).collection("websites").document(siteId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- One-shot fetchers for local-to-cloud migration on sign-in ---
    suspend fun fetchMessagesOnce(userId: String): Result<List<ChatMessage>> {
        val path = "users/$userId/messages"
        return try {
            val uid = requireMatchingUserId(userId)
            val snap = db.collection("users").document(uid).collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .get().await()
            Result.success(snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun fetchMemoriesOnce(userId: String): Result<List<AiMemory>> {
        val path = "users/$userId/memories"
        return try {
            val uid = requireMatchingUserId(userId)
            val snap = db.collection("users").document(uid).collection("memories")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .get().await()
            Result.success(snap.toObjects(AiMemory::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun fetchWorkflowsOnce(userId: String): Result<List<AutomationWorkflow>> {
        val path = "users/$userId/workflows"
        return try {
            val uid = requireMatchingUserId(userId)
            val snap = db.collection("users").document(uid).collection("workflows")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .get().await()
            Result.success(snap.toObjects(AutomationWorkflow::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun fetchWebsitesOnce(userId: String): Result<List<GeneratedWebsite>> {
        val path = "users/$userId/websites"
        return try {
            val uid = requireMatchingUserId(userId)
            val snap = db.collection("users").document(uid).collection("websites")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .get().await()
            Result.success(snap.toObjects(GeneratedWebsite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    // --- Cloud Vault: Personal Profile JSON & Routines ---
    fun observePersonalProfileVault(userId: String): Flow<PersonalProfileVault?> = flow {
        val uid = requireMatchingUserId(userId)
        val docPath = "users/$uid/vault/personal_profile"
        emitAll(
            db.collection("users").document(uid).collection("vault").document("personal_profile")
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(PersonalProfileVault::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, docPath)
                    }
                    throw error
                }
        )
    }

    suspend fun fetchPersonalProfileVault(userId: String): Result<PersonalProfileVault?> {
        val docPath = "users/$userId/vault/personal_profile"
        return try {
            val uid = requireMatchingUserId(userId)
            val snap = db.collection("users").document(uid).collection("vault").document("personal_profile")
                .get().await()
            val vault = if (snap.exists()) {
                snap.toObject(PersonalProfileVault::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else {
                null
            }
            Result.success(vault)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docPath)
            Result.failure(e)
        }
    }

    suspend fun savePersonalProfileVault(userId: String, profile: PersonalProfileJson): Result<Unit> {
        val docPath = "users/$userId/vault/personal_profile"
        return try {
            val uid = requireMatchingUserId(userId)
            val docRef = db.collection("users").document(uid).collection("vault").document("personal_profile")
            val existing = docRef.get().await()
            val mutableFields = mapOf(
                "fullName" to profile.fullName.trim().take(120),
                "nickname" to profile.nickname.trim().take(80),
                "dateOfBirth" to profile.dateOfBirth.trim().take(80),
                "morningRoutine" to profile.morningRoutine.trim().take(2000),
                "afternoonRoutine" to profile.afternoonRoutine.trim().take(2000),
                "nightRoutine" to profile.nightRoutine.trim().take(2000),
                "foodRoutine" to profile.foodRoutine.trim().take(2000),
                "medicineRoutine" to profile.medicineRoutine.trim().take(2000),
                "likes" to profile.likes.trim().take(2000),
                "dislikes" to profile.dislikes.trim().take(2000),
                "extraNotes" to profile.extraNotes.trim().take(4000),
                "updatedAtMs" to profile.updatedAtMs.coerceAtLeast(0L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!existing.exists()) {
                docRef.set(
                    mutableFields + mapOf(
                        "userId" to uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.update(mutableFields).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    // --- Cloud Vault: Assistant Preferences & API Keys ---
    fun observeAssistantConfigVault(userId: String): Flow<AssistantConfigVault?> = flow {
        val uid = requireMatchingUserId(userId)
        val docPath = "users/$uid/vault/assistant_config"
        emitAll(
            db.collection("users").document(uid).collection("vault").document("assistant_config")
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(AssistantConfigVault::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, docPath)
                    }
                    throw error
                }
        )
    }

    suspend fun fetchAssistantConfigVault(userId: String): Result<AssistantConfigVault?> {
        val docPath = "users/$userId/vault/assistant_config"
        return try {
            val uid = requireMatchingUserId(userId)
            val snap = db.collection("users").document(uid).collection("vault").document("assistant_config")
                .get().await()
            val vault = if (snap.exists()) {
                snap.toObject(AssistantConfigVault::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else {
                null
            }
            Result.success(vault)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveAssistantConfigVault(userId: String, prefs: MyraPreferences): Result<Unit> {
        val docPath = "users/$userId/vault/assistant_config"
        return try {
            val uid = requireMatchingUserId(userId)
            val docRef = db.collection("users").document(uid).collection("vault").document("assistant_config")
            val existing = docRef.get().await()
            val safeStyle = if (prefs.responseStyle in RESPONSE_STYLE_OPTIONS) prefs.responseStyle else "Detailed"
            val mutableFields = mapOf(
                "assistantName" to prefs.assistantName.trim().ifBlank { "MYRA" }.take(60),
                "personalityId" to prefs.personalityId.trim().ifBlank { "friendly" }.take(40),
                "customPersonalityPrompt" to prefs.customPersonalityPrompt.trim().take(2000),
                "responseStyle" to safeStyle,
                "voicePreset" to prefs.voicePreset.trim().ifBlank { "Aoede - Breezy" }.take(80),
                "voiceVolumePercent" to prefs.voiceVolumePercent.coerceIn(0, 100),
                "selectedEngineId" to prefs.selectedEngine.id.take(80),
                "openRouterApiKey" to prefs.openRouterApiKey.trim().take(500),
                "openRouterModel" to prefs.openRouterModel.trim().ifBlank { "openai/gpt-4o-mini" }.take(120),
                "groqApiKeys" to prefs.groqApiKeys.trim().take(2000),
                "geminiApiKey" to prefs.geminiApiKey.trim().take(500),
                "elevenLabsApiKey" to prefs.elevenLabsApiKey.trim().take(500),
                "voiceLanguageTag" to prefs.voiceLanguageTag.trim().ifBlank { "bn-BD" }.take(30),
                "autoSpeakReplies" to prefs.autoSpeakReplies,
                "wakeWordEnabled" to prefs.wakeWordEnabled,
                "speechRate" to prefs.speechRate.coerceIn(0.6f, 1.8f).toDouble(),
                "darkTheme" to prefs.darkTheme,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!existing.exists()) {
                docRef.set(
                    mutableFields + mapOf(
                        "userId" to uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.update(mutableFields).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }
}
