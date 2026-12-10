package com.example.core

import android.content.Context
import com.example.data.model.AiMemory
import com.example.data.model.AutomationWorkflow
import com.example.data.model.ChatMessage
import com.example.data.model.GeneratedWebsite
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

data class DailyTaskItem(
    val id: String,
    val title: String,
    val isDone: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class PersonalProfileJson(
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
    val updatedAtMs: Long = 0L
) {
    fun hasAnyData(): Boolean = listOf(
        fullName, nickname, dateOfBirth, morningRoutine, afternoonRoutine,
        nightRoutine, foodRoutine, medicineRoutine, likes, dislikes, extraNotes
    ).any { it.isNotBlank() }

    fun toPromptContext(): String {
        if (!hasAnyData()) return "No personal profile/routine entries saved in JSON yet."
        return buildString {
            if (fullName.isNotBlank()) appendLine("- Full Name: $fullName")
            if (nickname.isNotBlank()) appendLine("- Preferred Nickname: $nickname")
            if (dateOfBirth.isNotBlank()) appendLine("- Date of Birth: $dateOfBirth")
            if (morningRoutine.isNotBlank()) appendLine("- Morning Routine: $morningRoutine")
            if (afternoonRoutine.isNotBlank()) appendLine("- Afternoon Routine: $afternoonRoutine")
            if (nightRoutine.isNotBlank()) appendLine("- Night Routine: $nightRoutine")
            if (foodRoutine.isNotBlank()) appendLine("- Food / Meal Routine: $foodRoutine")
            if (medicineRoutine.isNotBlank()) appendLine("- Medicine Routine: $medicineRoutine")
            if (likes.isNotBlank()) appendLine("- Likes & Favorites: $likes")
            if (dislikes.isNotBlank()) appendLine("- Dislikes & Things to Avoid: $dislikes")
            if (extraNotes.isNotBlank()) appendLine("- Additional Personal Notes: $extraNotes")
        }.trim()
    }
}

class LocalJsonStore private constructor(private val context: Context) {

    private val appContext = context.applicationContext
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ioMutex = Mutex()
    private val initCompleted = CompletableDeferred<Unit>()
    private val persistRequested = AtomicBoolean(false)
    @Volatile
    private var profileModifiedBeforeInit = false

    private val profileFile = File(appContext.filesDir, PROFILE_FILE_NAME)
    private val cacheFile = File(appContext.filesDir, APP_CACHE_FILE_NAME)

    private val _personalProfile = MutableStateFlow(PersonalProfileJson())
    val personalProfile: StateFlow<PersonalProfileJson> = _personalProfile.asStateFlow()

    private val _cachedMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val cachedMessages: StateFlow<List<ChatMessage>> = _cachedMessages.asStateFlow()

    private val _cachedMemories = MutableStateFlow<List<AiMemory>>(emptyList())
    val cachedMemories: StateFlow<List<AiMemory>> = _cachedMemories.asStateFlow()

    private val _cachedWorkflows = MutableStateFlow<List<AutomationWorkflow>>(emptyList())
    val cachedWorkflows: StateFlow<List<AutomationWorkflow>> = _cachedWorkflows.asStateFlow()

    private val _cachedWebsites = MutableStateFlow<List<GeneratedWebsite>>(emptyList())
    val cachedWebsites: StateFlow<List<GeneratedWebsite>> = _cachedWebsites.asStateFlow()

    private val _dailyTasks = MutableStateFlow<List<DailyTaskItem>>(emptyList())
    val dailyTasks: StateFlow<List<DailyTaskItem>> = _dailyTasks.asStateFlow()

    init {
        ioScope.launch {
            try {
                ioMutex.withLock {
                    if (profileFile.exists()) {
                        val loaded = loadProfileSync()
                        if (!profileModifiedBeforeInit && loaded.hasAnyData()) {
                            _personalProfile.value = loaded
                        }
                    } else {
                        writeFileAtomically(profileFile, profileToJson(_personalProfile.value).toString(2))
                    }

                    if (cacheFile.exists()) {
                        loadCacheSync()
                    } else {
                        writeFileAtomically(cacheFile, buildAppCacheJson().toString())
                    }
                }
            } finally {
                initCompleted.complete(Unit)
            }
        }
    }

    suspend fun awaitLoaded() {
        initCompleted.await()
    }

    fun getProfileFilePath(): String = profileFile.absolutePath

    fun getAppCacheFilePath(): String = cacheFile.absolutePath

    suspend fun savePersonalProfile(profile: PersonalProfileJson) {
        profileModifiedBeforeInit = true
        val updated = profile.copy(updatedAtMs = System.currentTimeMillis())
        _personalProfile.value = updated
        withContext(Dispatchers.IO) {
            ioMutex.withLock {
                writeFileAtomically(profileFile, profileToJson(updated).toString(2))
            }
        }
    }

    suspend fun restorePersonalProfileFromCloud(profile: PersonalProfileJson) {
        profileModifiedBeforeInit = true
        _personalProfile.value = profile
        withContext(Dispatchers.IO) {
            ioMutex.withLock {
                writeFileAtomically(profileFile, profileToJson(profile).toString(2))
            }
        }
    }

    suspend fun resetAllForAccountSwitch() {
        profileModifiedBeforeInit = true
        val emptyProfile = PersonalProfileJson()
        _personalProfile.value = emptyProfile
        _cachedMessages.value = emptyList()
        _cachedMemories.value = emptyList()
        _cachedWorkflows.value = emptyList()
        _cachedWebsites.value = emptyList()
        withContext(Dispatchers.IO) {
            ioMutex.withLock {
                writeFileAtomically(profileFile, profileToJson(emptyProfile).toString(2))
                writeFileAtomically(cacheFile, buildAppCacheJson().toString())
            }
        }
    }

    suspend fun updateProfileField(field: String, value: String): Boolean {
        val clean = value.trim()
        if (clean.isBlank()) return false
        val current = _personalProfile.value
        val updated = when (field) {
            "fullName" -> current.copy(fullName = clean)
            "nickname" -> current.copy(nickname = clean)
            "birthDate", "dateOfBirth" -> current.copy(dateOfBirth = clean)
            "morningRoutine" -> current.copy(
                morningRoutine = if (current.morningRoutine.isBlank()) clean else if (current.morningRoutine.contains(clean, true)) current.morningRoutine else "${current.morningRoutine}\n$clean"
            )
            "afternoonRoutine" -> current.copy(
                afternoonRoutine = if (current.afternoonRoutine.isBlank()) clean else if (current.afternoonRoutine.contains(clean, true)) current.afternoonRoutine else "${current.afternoonRoutine}\n$clean"
            )
            "nightRoutine" -> current.copy(
                nightRoutine = if (current.nightRoutine.isBlank()) clean else if (current.nightRoutine.contains(clean, true)) current.nightRoutine else "${current.nightRoutine}\n$clean"
            )
            "foodRoutine" -> current.copy(
                foodRoutine = if (current.foodRoutine.isBlank()) clean else if (current.foodRoutine.contains(clean, true)) current.foodRoutine else "${current.foodRoutine}\n$clean"
            )
            "medicineRoutine" -> current.copy(
                medicineRoutine = if (current.medicineRoutine.isBlank()) clean else if (current.medicineRoutine.contains(clean, true)) current.medicineRoutine else "${current.medicineRoutine}\n$clean"
            )
            "likes" -> current.copy(
                likes = if (current.likes.isBlank()) clean else if (current.likes.contains(clean, true)) current.likes else "${current.likes}, $clean"
            )
            "dislikes" -> current.copy(
                dislikes = if (current.dislikes.isBlank()) clean else if (current.dislikes.contains(clean, true)) current.dislikes else "${current.dislikes}, $clean"
            )
            "customNotes", "extraNotes" -> current.copy(
                extraNotes = if (current.extraNotes.isBlank()) clean else if (current.extraNotes.contains(clean, true)) current.extraNotes else "${current.extraNotes}\n$clean"
            )
            else -> return false
        }
        savePersonalProfile(updated)
        return true
    }

    suspend fun addLocalChatMessage(
        userId: String,
        role: String,
        content: String,
        mode: String,
        modelUsed: String
    ) {
        val msg = ChatMessage(
            id = "local_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}",
            userId = userId,
            role = role,
            content = content,
            mode = mode,
            modelUsed = modelUsed
        )
        val updated = (_cachedMessages.value + msg).takeLast(200)
        _cachedMessages.value = updated
        persistAppCache()
    }

    suspend fun clearLocalChats() {
        _cachedMessages.value = emptyList()
        persistAppCache()
    }

    suspend fun syncMessagesFromCloud(messages: List<ChatMessage>) {
        if (messages.isEmpty() && _cachedMessages.value.isNotEmpty()) return
        _cachedMessages.value = messages.takeLast(200)
        persistAppCache()
    }

    suspend fun addLocalMemory(
        userId: String,
        title: String,
        content: String,
        category: String,
        pinned: Boolean = true
    ) {
        val cleanTitle = title.trim()
        val cleanContent = content.trim()
        if (cleanTitle.isBlank() || cleanContent.isBlank()) return
        val mem = AiMemory(
            id = "local_mem_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}",
            userId = userId,
            title = cleanTitle,
            content = cleanContent,
            category = category,
            pinned = pinned
        )
        val deduped = _cachedMemories.value.filterNot {
            it.title.equals(mem.title, ignoreCase = true) &&
                it.content.equals(mem.content, ignoreCase = true)
        }
        _cachedMemories.value = (listOf(mem) + deduped).take(150)
        persistAppCache()
    }

    suspend fun seedBuiltInSampleMemories(userId: String): List<AiMemory> {
        val existing = _cachedMemories.value
        val existingKeys = existing.map {
            it.title.trim().lowercase() to it.content.trim().lowercase()
        }.toSet()
        val toAdd = BUILT_IN_SAMPLE_MEMORIES.mapNotNull { sample ->
            val key = sample.title.trim().lowercase() to sample.content.trim().lowercase()
            if (key in existingKeys) null
            else AiMemory(
                id = "${sample.idPrefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}",
                userId = userId,
                title = sample.title,
                content = sample.content,
                category = sample.category,
                pinned = true
            )
        }
        if (toAdd.isNotEmpty()) {
            _cachedMemories.value = (toAdd + existing).take(150)
            persistAppCache()
        }
        return toAdd
    }

    suspend fun toggleLocalMemoryPinned(memoryId: String, pinned: Boolean) {
        _cachedMemories.value = _cachedMemories.value.map {
            if (it.id == memoryId) it.copy(pinned = pinned) else it
        }
        persistAppCache()
    }

    suspend fun deleteLocalMemory(memoryId: String) {
        _cachedMemories.value = _cachedMemories.value.filterNot { it.id == memoryId }
        persistAppCache()
    }

    suspend fun syncMemoriesFromCloud(memories: List<AiMemory>) {
        _cachedMemories.value = memories
        persistAppCache()
    }

    suspend fun addLocalWorkflow(workflow: AutomationWorkflow) {
        val item = if (workflow.id.isBlank()) {
            workflow.copy(id = "local_wf_${System.currentTimeMillis()}")
        } else {
            workflow
        }
        _cachedWorkflows.value = listOf(item) + _cachedWorkflows.value
        persistAppCache()
    }

    suspend fun toggleLocalWorkflow(workflowId: String, enabled: Boolean) {
        _cachedWorkflows.value = _cachedWorkflows.value.map {
            if (it.id == workflowId) it.copy(enabled = enabled) else it
        }
        persistAppCache()
    }

    suspend fun incrementLocalWorkflowRunCount(workflowId: String) {
        _cachedWorkflows.value = _cachedWorkflows.value.map {
            if (it.id == workflowId) it.copy(runCount = it.runCount + 1) else it
        }
        persistAppCache()
    }

    suspend fun deleteLocalWorkflow(workflowId: String) {
        _cachedWorkflows.value = _cachedWorkflows.value.filterNot { it.id == workflowId }
        persistAppCache()
    }

    suspend fun syncWorkflowsFromCloud(workflows: List<AutomationWorkflow>) {
        if (workflows.isEmpty() && _cachedWorkflows.value.isNotEmpty()) {
            return
        }
        val localUnsynced = _cachedWorkflows.value.filter { localWf ->
            (localWf.id.startsWith("wf_") || localWf.id.startsWith("local_wf_")) &&
                workflows.none {
                    it.id == localWf.id ||
                        (it.name == localWf.name && it.actionType == localWf.actionType && it.actionParam == localWf.actionParam)
                }
        }
        _cachedWorkflows.value = workflows + localUnsynced
        persistAppCache()
    }

    suspend fun addLocalWebsite(site: GeneratedWebsite) {
        val item = if (site.id.isBlank()) {
            site.copy(id = "local_web_${System.currentTimeMillis()}")
        } else {
            site
        }
        _cachedWebsites.value = listOf(item) + _cachedWebsites.value
        persistAppCache()
    }

    suspend fun deleteLocalWebsite(siteId: String) {
        _cachedWebsites.value = _cachedWebsites.value.filterNot { it.id == siteId }
        persistAppCache()
    }

    suspend fun syncWebsitesFromCloud(sites: List<GeneratedWebsite>) {
        _cachedWebsites.value = sites
        persistAppCache()
    }

    suspend fun addDailyTask(title: String): DailyTaskItem? {
        val clean = title.trim()
        if (clean.isBlank()) return null
        val item = DailyTaskItem(
            id = "task_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}",
            title = clean,
            isDone = false
        )
        _dailyTasks.value = listOf(item) + _dailyTasks.value
        persistAppCache()
        return item
    }

    suspend fun toggleDailyTask(taskId: String) {
        _dailyTasks.value = _dailyTasks.value.map {
            if (it.id == taskId) it.copy(isDone = !it.isDone) else it
        }
        persistAppCache()
    }

    suspend fun deleteDailyTask(taskId: String) {
        _dailyTasks.value = _dailyTasks.value.filterNot { it.id == taskId }
        persistAppCache()
    }

    fun exportFullJsonString(): String {
        return JSONObject()
            .put("schemaVersion", 1)
            .put("exportedAtMs", System.currentTimeMillis())
            .put("personalProfile", profileToJson(_personalProfile.value))
            .put("appData", buildAppCacheJson())
            .toString(4)
    }

    suspend fun importFullJsonString(rawJson: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val root = JSONObject(rawJson)
            val profileObj = if (root.has("personalProfile")) {
                root.getJSONObject("personalProfile")
            } else if (root.has("dateOfBirth") || root.has("morningRoutine") || root.has("fullName")) {
                root
            } else {
                null
            }

            if (profileObj != null) {
                val parsedProfile = jsonToProfile(profileObj)
                _personalProfile.value = parsedProfile
                ioMutex.withLock {
                    writeFileAtomically(profileFile, profileToJson(parsedProfile).toString(4))
                }
            }

            val appObj = root.optJSONObject("appData")
            if (appObj != null) {
                parseAppCacheJson(appObj)
                persistAppCache()
            }

            Result.success("Imported personal JSON vault successfully.")
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Invalid JSON file: ${e.message}"))
        }
    }

    private fun persistAppCache() {
        if (persistRequested.compareAndSet(false, true)) {
            ioScope.launch {
                delay(150L)
                persistRequested.set(false)
                ioMutex.withLock {
                    writeFileAtomically(cacheFile, buildAppCacheJson().toString())
                }
            }
        }
    }

    private fun loadProfileSync(): PersonalProfileJson {
        if (!profileFile.exists()) return PersonalProfileJson()
        return try {
            val text = profileFile.readText()
            if (text.isBlank()) return PersonalProfileJson()
            jsonToProfile(JSONObject(text))
        } catch (_: Exception) {
            PersonalProfileJson()
        }
    }

    private fun loadCacheSync() {
        if (!cacheFile.exists()) return
        try {
            val text = cacheFile.readText()
            if (text.isBlank()) return
            parseAppCacheJson(JSONObject(text))
        } catch (_: Exception) {
        }
    }

    private fun profileToJson(p: PersonalProfileJson): JSONObject = JSONObject()
        .put("fullName", p.fullName)
        .put("nickname", p.nickname)
        .put("dateOfBirth", p.dateOfBirth)
        .put("morningRoutine", p.morningRoutine)
        .put("afternoonRoutine", p.afternoonRoutine)
        .put("nightRoutine", p.nightRoutine)
        .put("foodRoutine", p.foodRoutine)
        .put("medicineRoutine", p.medicineRoutine)
        .put("likes", p.likes)
        .put("dislikes", p.dislikes)
        .put("extraNotes", p.extraNotes)
        .put("updatedAtMs", p.updatedAtMs)

    private fun jsonToProfile(json: JSONObject): PersonalProfileJson = PersonalProfileJson(
        fullName = json.optString("fullName", ""),
        nickname = json.optString("nickname", ""),
        dateOfBirth = json.optString("dateOfBirth", ""),
        morningRoutine = json.optString("morningRoutine", ""),
        afternoonRoutine = json.optString("afternoonRoutine", ""),
        nightRoutine = json.optString("nightRoutine", ""),
        foodRoutine = json.optString("foodRoutine", ""),
        medicineRoutine = json.optString("medicineRoutine", ""),
        likes = json.optString("likes", ""),
        dislikes = json.optString("dislikes", ""),
        extraNotes = json.optString("extraNotes", ""),
        updatedAtMs = json.optLong("updatedAtMs", System.currentTimeMillis())
    )

    private fun buildAppCacheJson(): JSONObject {
        val msgs = JSONArray().apply {
            _cachedMessages.value.takeLast(200).forEach { m ->
                put(
                    JSONObject()
                        .put("id", m.id)
                        .put("userId", m.userId)
                        .put("role", m.role)
                        .put("content", m.content)
                        .put("mode", m.mode)
                        .put("modelUsed", m.modelUsed)
                )
            }
        }
        val mems = JSONArray().apply {
            _cachedMemories.value.forEach { mem ->
                put(
                    JSONObject()
                        .put("id", mem.id)
                        .put("userId", mem.userId)
                        .put("title", mem.title)
                        .put("content", mem.content)
                        .put("category", mem.category)
                        .put("pinned", mem.pinned)
                )
            }
        }
        val wfs = JSONArray().apply {
            _cachedWorkflows.value.forEach { wf ->
                put(
                    JSONObject()
                        .put("id", wf.id)
                        .put("userId", wf.userId)
                        .put("name", wf.name)
                        .put("triggerType", wf.triggerType)
                        .put("voicePhrase", wf.voicePhrase)
                        .put("scheduleTime", wf.scheduleTime)
                        .put("actionType", wf.actionType)
                        .put("actionParam", wf.actionParam)
                        .put("enabled", wf.enabled)
                        .put("runCount", wf.runCount)
                )
            }
        }
        val webs = JSONArray().apply {
            _cachedWebsites.value.forEach { site ->
                put(
                    JSONObject()
                        .put("id", site.id)
                        .put("userId", site.userId)
                        .put("title", site.title)
                        .put("prompt", site.prompt)
                        .put("htmlCode", site.htmlCode)
                        .put("cssCode", site.cssCode)
                        .put("jsCode", site.jsCode)
                        .put("deployGuide", site.deployGuide)
                )
            }
        }
        val tasks = JSONArray().apply {
            _dailyTasks.value.forEach { t ->
                put(
                    JSONObject()
                        .put("id", t.id)
                        .put("title", t.title)
                        .put("isDone", t.isDone)
                        .put("createdAtMs", t.createdAtMs)
                )
            }
        }
        return JSONObject()
            .put("chats", msgs)
            .put("memories", mems)
            .put("workflows", wfs)
            .put("websites", webs)
            .put("dailyTasks", tasks)
    }

    private fun parseAppCacheJson(root: JSONObject) {
        val msgsArray = root.optJSONArray("chats")
        if (msgsArray != null) {
            val list = buildList {
                for (i in 0 until msgsArray.length()) {
                    val o = msgsArray.getJSONObject(i)
                    add(
                        ChatMessage(
                            id = o.optString("id", "local_$i"),
                            userId = o.optString("userId", ""),
                            role = o.optString("role", "user"),
                            content = o.optString("content", ""),
                            mode = o.optString("mode", "chat"),
                            modelUsed = o.optString("modelUsed", "offline-json")
                        )
                    )
                }
            }
            _cachedMessages.value = list
        }

        val memsArray = root.optJSONArray("memories")
        if (memsArray != null) {
            val list = buildList {
                for (i in 0 until memsArray.length()) {
                    val o = memsArray.getJSONObject(i)
                    add(
                        AiMemory(
                            id = o.optString("id", "local_mem_$i"),
                            userId = o.optString("userId", ""),
                            title = o.optString("title", ""),
                            content = o.optString("content", ""),
                            category = o.optString("category", "fact"),
                            pinned = o.optBoolean("pinned", true)
                        )
                    )
                }
            }
            _cachedMemories.value = list
        }

        val wfsArray = root.optJSONArray("workflows")
        if (wfsArray != null) {
            val list = buildList {
                for (i in 0 until wfsArray.length()) {
                    val o = wfsArray.getJSONObject(i)
                    add(
                        AutomationWorkflow(
                            id = o.optString("id", "local_wf_$i"),
                            userId = o.optString("userId", ""),
                            name = o.optString("name", ""),
                            triggerType = o.optString("triggerType", "manual"),
                            voicePhrase = o.optString("voicePhrase", ""),
                            scheduleTime = o.optString("scheduleTime", ""),
                            actionType = o.optString("actionType", "ai_briefing"),
                            actionParam = o.optString("actionParam", ""),
                            enabled = o.optBoolean("enabled", true),
                            runCount = o.optLong("runCount", 0L)
                        )
                    )
                }
            }
            _cachedWorkflows.value = list
        }

        val websArray = root.optJSONArray("websites")
        if (websArray != null) {
            val list = buildList {
                for (i in 0 until websArray.length()) {
                    val o = websArray.getJSONObject(i)
                    add(
                        GeneratedWebsite(
                            id = o.optString("id", "local_web_$i"),
                            userId = o.optString("userId", ""),
                            title = o.optString("title", ""),
                            prompt = o.optString("prompt", ""),
                            htmlCode = o.optString("htmlCode", ""),
                            cssCode = o.optString("cssCode", ""),
                            jsCode = o.optString("jsCode", ""),
                            deployGuide = o.optString("deployGuide", "")
                        )
                    )
                }
            }
            _cachedWebsites.value = list
        }

        val tasksArray = root.optJSONArray("dailyTasks")
        if (tasksArray != null) {
            val list = buildList {
                for (i in 0 until tasksArray.length()) {
                    val o = tasksArray.getJSONObject(i)
                    add(
                        DailyTaskItem(
                            id = o.optString("id", "task_$i"),
                            title = o.optString("title", ""),
                            isDone = o.optBoolean("isDone", false),
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis())
                        )
                    )
                }
            }
            _dailyTasks.value = list
        }
    }

    private fun writeFileAtomically(target: File, text: String) {
        val temp = File(target.parentFile, "${target.name}.tmp")
        temp.writeText(text)
        if (!temp.renameTo(target)) {
            target.writeText(text)
            temp.delete()
        }
    }

    data class SampleMemoryTemplate(
        val idPrefix: String,
        val title: String,
        val content: String,
        val category: String
    )

    companion object {
        const val PROFILE_FILE_NAME = "myra_personal_profile.json"
        const val APP_CACHE_FILE_NAME = "myra_app_data.json"

        val BUILT_IN_SAMPLE_MEMORIES = listOf(
            SampleMemoryTemplate(
                idPrefix = "sample_lang",
                title = "ভাষার পছন্দ (Language)",
                content = "আমার সাথে সবসময় স্পষ্ট ও স্বাভাবিক বাংলায় কথা বলবে; প্রয়োজন ছাড়া ইংরেজি বা হিন্দি ব্যবহার করবে না।",
                category = "preference"
            ),
            SampleMemoryTemplate(
                idPrefix = "sample_recall",
                title = "কথোপকথন ও মেমোরি (Recall)",
                content = "আমার সাথে বলা সব গুরুত্বপূর্ণ কথা, নাম, পছন্দ, পরিকল্পনা ও রুটিন মনে রাখবে এবং পরের কথোপকথনে ব্যবহার করবে।",
                category = "fact"
            ),
            SampleMemoryTemplate(
                idPrefix = "sample_routine",
                title = "দৈনন্দিন রুটিন (Routine)",
                content = "সকালে দিনের কাজের পরিকল্পনা, দুপুরে খাবারের সময় এবং রাতে বিশ্রাম ও ওষুধের কথা মনে করিয়ে দেবে।",
                category = "routine"
            ),
            SampleMemoryTemplate(
                idPrefix = "sample_comms",
                title = "হোয়াটসঅ্যাপ ও কল (Contacts)",
                content = "কারও নাম বলে হোয়াটসঅ্যাপে মেসেজ পাঠাতে বা কল করতে বললে কন্টাক্ট থেকে নম্বর খুঁজে দ্রুত সাহায্য করবে।",
                category = "contact"
            ),
            SampleMemoryTemplate(
                idPrefix = "sample_work",
                title = "অটোমেশন ও পিসি (Work)",
                content = "ব্লুটুথ পিসি রিমোট, ইউটিউব প্লে এবং ফেসবুকে পোস্ট করার ভয়েস কমান্ড দিলে দ্রুত সম্পন্ন করবে।",
                category = "project"
            ),
            SampleMemoryTemplate(
                idPrefix = "sample_tone",
                title = "উত্তরের ধরন (Voice Tone)",
                content = "সবসময় আন্তরিক, বন্ধুত্বপূর্ণ এবং সহজ ১ থেকে ৩ বাক্যে উত্তর দেবে।",
                category = "preference"
            )
        )

        @Volatile
        private var instance: LocalJsonStore? = null

        fun getInstance(context: Context): LocalJsonStore {
            return instance ?: synchronized(this) {
                instance ?: LocalJsonStore(context.applicationContext).also { instance = it }
            }
        }
    }
}
