package com.example.viewmodel

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.core.AiEngine
import com.example.core.ConnectivityObserver
import com.example.core.DailyTaskItem
import com.example.core.LocalJsonStore
import com.example.core.MyraPreferences
import com.example.core.PersonalProfileJson
import com.example.core.SettingsDataStore
import com.example.data.model.AiMemory
import com.example.data.model.AutomationWorkflow
import com.example.data.model.ChatMessage
import com.example.data.model.NewsArticle
import com.example.data.model.UiState
import com.example.data.repository.MyraFirestoreRepository
import com.example.service.BluetoothPeerController
import com.example.service.GeminiAiService
import com.example.service.GitHubUpdateService
import com.example.service.GitHubUpdateStatus
import com.example.service.IrRemoteEngine
import com.example.service.MyraAccessibilityService
import com.example.service.MyraScreenShareService
import com.example.service.OfflineAssistantEngine
import com.example.service.OpenRouterAndWebService
import com.example.service.PcHidController
import com.example.service.SystemControlEngine
import com.example.service.TaskScheduler
import com.example.service.VoiceEngine
import com.example.service.VoiceStatus
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MyraMainViewModel(
    private val appContext: Context,
    private val currentUserId: String,
    private val displayName: String,
    private val email: String?,
    private val repository: MyraFirestoreRepository?,
    private val geminiService: GeminiAiService,
    private val openRouterService: OpenRouterAndWebService,
    private val voiceEngine: VoiceEngine,
    private val systemControl: SystemControlEngine,
    private val settingsStore: SettingsDataStore,
    private val localJsonStore: LocalJsonStore = LocalJsonStore.getInstance(appContext),
    private val connectivityObserver: ConnectivityObserver = ConnectivityObserver(appContext)
) : ViewModel() {

    private val pcHidController = PcHidController.getInstance(appContext)
    private val bluetoothPeer = BluetoothPeerController.getInstance(appContext)
    private val irEngine = IrRemoteEngine.getInstance(appContext)
    private val offlineEngine = OfflineAssistantEngine(systemControl, pcHidController, bluetoothPeer, irEngine, appContext)
    private val gitHubUpdateService = GitHubUpdateService()

    val preferences: StateFlow<MyraPreferences> = settingsStore.preferences
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = MyraPreferences()
        )

    val isOnline: StateFlow<Boolean> = combine(
        connectivityObserver.isOnline,
        preferences
    ) { networkOnline, prefs ->
        networkOnline && !prefs.forceOfflineMode
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = connectivityObserver.isOnline.value
    )

    val personalProfile: StateFlow<PersonalProfileJson> = localJsonStore.personalProfile

    private val cloudMessagesFlow = repository?.observeMessages(currentUserId)
        ?.onEach { list -> localJsonStore.syncMessagesFromCloud(list) }
        ?.catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            Log.w(TAG, "Cloud messages stream fallback to local JSON", fsErr ?: error)
            emit(localJsonStore.cachedMessages.value)
        }
        ?: flowOf(emptyList())

    val messagesState: StateFlow<UiState<List<ChatMessage>>> = combine(
        localJsonStore.cachedMessages,
        cloudMessagesFlow
    ) { localList, cloudList ->
        val merged = if (repository != null && cloudList.isNotEmpty()) cloudList else localList
        UiState.Success(merged) as UiState<List<ChatMessage>>
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = UiState.Success(localJsonStore.cachedMessages.value)
    )

    private val cloudMemoriesFlow = repository?.observeMemories(currentUserId)
        ?.onEach { list -> localJsonStore.syncMemoriesFromCloud(list) }
        ?.catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            Log.w(TAG, "Cloud memories stream fallback to local JSON", fsErr ?: error)
            emit(localJsonStore.cachedMemories.value)
        }
        ?: flowOf(emptyList())

    val memoriesState: StateFlow<UiState<List<AiMemory>>> = combine(
        localJsonStore.cachedMemories,
        cloudMemoriesFlow
    ) { localList, cloudList ->
        val merged = if (repository != null && cloudList.isNotEmpty()) cloudList else localList
        UiState.Success(merged) as UiState<List<AiMemory>>
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = UiState.Success(localJsonStore.cachedMemories.value)
    )

    val voiceStatus: StateFlow<VoiceStatus> = voiceEngine.status
    val isVoiceSessionActive: StateFlow<Boolean> = voiceEngine.isSessionActive
    val isVoiceMuted: StateFlow<Boolean> = voiceEngine.isMuted
    val isMicListeningNow: StateFlow<Boolean> = voiceEngine.isMicListeningNow
    val isUserSpeaking: StateFlow<Boolean> = voiceEngine.isUserSpeaking
    val isVoiceTranscribing: StateFlow<Boolean> = voiceEngine.isTranscribing
    val isVoiceSynthesizing: StateFlow<Boolean> = voiceEngine.isSynthesizingSpeech
    val partialTranscript: StateFlow<String> = voiceEngine.partialTranscript
    val rmsLevel: StateFlow<Float> = voiceEngine.rmsLevel
    val voiceError: StateFlow<String?> = voiceEngine.errorMessage

    private val _isLiveCallScreenOpen = MutableStateFlow(false)
    val isLiveCallScreenOpen: StateFlow<Boolean> = _isLiveCallScreenOpen.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _streamingReply = MutableStateFlow("")
    val streamingReply: StateFlow<String> = _streamingReply.asStateFlow()

    private var activePromptJob: Job? = null
    @Volatile
    private var lastLocalSettingsEditAtMs: Long = 0L
    private var settingsSyncJob: Job? = null

    private val _deepResearchMode = MutableStateFlow(false)
    val deepResearchMode: StateFlow<Boolean> = _deepResearchMode.asStateFlow()

    private val _actionBanner = MutableStateFlow<String?>(null)
    val actionBanner: StateFlow<String?> = _actionBanner.asStateFlow()

    private val _errorBanner = MutableStateFlow<String?>(null)
    val errorBanner: StateFlow<String?> = _errorBanner.asStateFlow()

    private val _isTestingGroqKey = MutableStateFlow(false)
    val isTestingGroqKey: StateFlow<Boolean> = _isTestingGroqKey.asStateFlow()

    private val _isTestingOpenRouterKey = MutableStateFlow(false)
    val isTestingOpenRouterKey: StateFlow<Boolean> = _isTestingOpenRouterKey.asStateFlow()

    private val _isCheckingAppUpdate = MutableStateFlow(false)
    val isCheckingAppUpdate: StateFlow<Boolean> = _isCheckingAppUpdate.asStateFlow()

    private val _gitHubUpdateStatus = MutableStateFlow<GitHubUpdateStatus?>(null)
    val gitHubUpdateStatus: StateFlow<GitHubUpdateStatus?> = _gitHubUpdateStatus.asStateFlow()

    private val _gitHubUpdateError = MutableStateFlow<String?>(null)
    val gitHubUpdateError: StateFlow<String?> = _gitHubUpdateError.asStateFlow()

    private val _liveNewsArticles = MutableStateFlow<List<NewsArticle>>(emptyList())
    val liveNewsArticles: StateFlow<List<NewsArticle>> = _liveNewsArticles.asStateFlow()

    private val _liveNewsTitle = MutableStateFlow("Top Live Headlines")
    val liveNewsTitle: StateFlow<String> = _liveNewsTitle.asStateFlow()

    private val _hudHeadlines = MutableStateFlow<List<NewsArticle>>(emptyList())
    val hudHeadlines: StateFlow<List<NewsArticle>> = _hudHeadlines.asStateFlow()

    private val _isLiveCameraOn = MutableStateFlow(false)
    val isLiveCameraOn: StateFlow<Boolean> = _isLiveCameraOn.asStateFlow()

    private val _isFrontCamera = MutableStateFlow(true)
    val isFrontCamera: StateFlow<Boolean> = _isFrontCamera.asStateFlow()

    val isScreenSharing: StateFlow<Boolean> = MyraScreenShareService.isScreenSharing
    val dailyTasks: StateFlow<List<DailyTaskItem>> = localJsonStore.dailyTasks

    private val _batteryPercent = MutableStateFlow(100)
    val batteryPercent: StateFlow<Int> = _batteryPercent.asStateFlow()

    private val _cloudSyncStatus = MutableStateFlow(
        if (repository == null) "Device JSON only (Offline)" else "Syncing Google vault..."
    )
    val cloudSyncStatus: StateFlow<String> = _cloudSyncStatus.asStateFlow()

    init {
        voiceEngine.setOnBargeInListener {
            openRouterService.stopElevenLabsPlayback()
            activePromptJob?.cancel()
            activePromptJob = null
            _isGenerating.value = false
            _streamingReply.value = ""
        }
        voiceEngine.setVoiceAudioTurnHandler { wavBytes, triggeredViaBargeIn ->
            handleSinglePassVoiceTurn(wavBytes, triggeredViaBargeIn)
        }
        voiceEngine.setAudioTranscriber { wavBytes ->
            transcribeSpokenWav(wavBytes)
        }
        voiceEngine.setCloudTtsSynthesizer { text, preset ->
            synthesizeCloudFemaleSpeech(text, preset)
        }
        viewModelScope.launch(Dispatchers.IO) {
            _batteryPercent.value = systemControl.readBatteryPercent()
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val currentPrefs = settingsStore.preferences.first()
                if (!currentPrefs.forceOfflineMode &&
                    currentPrefs.githubRepo.isNotBlank() &&
                    connectivityObserver.checkCurrentConnectivity()
                ) {
                    gitHubUpdateService.checkForUpdates(
                        repoInput = currentPrefs.githubRepo,
                        token = currentPrefs.githubToken,
                        installedVersionName = BuildConfig.VERSION_NAME,
                        installedVersionCode = BuildConfig.VERSION_CODE
                    ).onSuccess { status ->
                        _gitHubUpdateStatus.value = status
                    }
                }
            }
        }
        if (repository == null) {
            viewModelScope.launch {
                if (!settingsStore.isBnDefaultMigratedV3()) {
                    settingsStore.setVoiceLanguage("bn-BD")
                    settingsStore.markBnDefaultMigratedV3()
                }
                if (!settingsStore.isVoiceLockV1Migrated()) {
                    settingsStore.markVoiceLockV1Migrated()
                }
                localJsonStore.awaitLoaded()
                if (!settingsStore.isSampleMemoriesSeededV1()) {
                    if (localJsonStore.cachedMemories.value.isEmpty()) {
                        localJsonStore.seedBuiltInSampleMemories(currentUserId)
                    }
                    settingsStore.markSampleMemoriesSeededV1()
                }
            }
        } else {
            viewModelScope.launch {
                performInitialCloudAccountSync()
                startCloudVaultListeners()
            }
        }
        viewModelScope.launch {
            preferences.collect { prefs ->
                voiceEngine.updateSettings(
                    languageTag = prefs.voiceLanguageTag,
                    speechRate = prefs.speechRate,
                    voicePreset = prefs.voicePreset,
                    assistantName = prefs.assistantName,
                    forceOffline = prefs.forceOfflineMode,
                    volumePercent = prefs.voiceVolumePercent,
                    bengaliOnlyLock = prefs.bengaliOnlyLock,
                    femaleVoiceLock = prefs.femaleVoiceLock
                )
            }
        }
    }

    private suspend fun performInitialCloudAccountSync() {
        val repo = repository ?: return
        try {
            localJsonStore.awaitLoaded()
            _cloudSyncStatus.value = "Restoring your Google vault..."
            val previousUid = settingsStore.getLastOwnerUid()
            val isSwitchingAuthenticatedUser = previousUid.isNotBlank() &&
                previousUid != "offline_local_user" &&
                previousUid != currentUserId

            if (isSwitchingAuthenticatedUser) {
                localJsonStore.resetAllForAccountSwitch()
                settingsStore.clearUserDataForAccountSwitch()
            }
            settingsStore.setLastOwnerUid(currentUserId)

            // 1. Restore or back up Personal Profile JSON
            val localProfile = localJsonStore.personalProfile.value
            val cloudProfileRes = repo.fetchPersonalProfileVault(currentUserId)
            val cloudProfile = cloudProfileRes.getOrNull()
            if (cloudProfile != null) {
                val restored = PersonalProfileJson(
                    fullName = cloudProfile.fullName,
                    nickname = cloudProfile.nickname,
                    dateOfBirth = cloudProfile.dateOfBirth,
                    morningRoutine = cloudProfile.morningRoutine,
                    afternoonRoutine = cloudProfile.afternoonRoutine,
                    nightRoutine = cloudProfile.nightRoutine,
                    foodRoutine = cloudProfile.foodRoutine,
                    medicineRoutine = cloudProfile.medicineRoutine,
                    likes = cloudProfile.likes,
                    dislikes = cloudProfile.dislikes,
                    extraNotes = cloudProfile.extraNotes,
                    updatedAtMs = cloudProfile.updatedAtMs
                )
                if (isSwitchingAuthenticatedUser ||
                    !localProfile.hasAnyData() ||
                    (restored.hasAnyData() && cloudProfile.updatedAtMs >= localProfile.updatedAtMs)
                ) {
                    localJsonStore.restorePersonalProfileFromCloud(restored)
                } else if (localProfile.hasAnyData() && localProfile.updatedAtMs > cloudProfile.updatedAtMs) {
                    repo.savePersonalProfileVault(currentUserId, localProfile)
                }
            } else if (cloudProfileRes.isSuccess && localProfile.hasAnyData()) {
                repo.savePersonalProfileVault(currentUserId, localProfile)
            }

            // 2. Restore or back up Settings & API Keys
            val localPrefs = settingsStore.preferences.first()
            val cloudConfigRes = repo.fetchAssistantConfigVault(currentUserId)
            val cloudConfig = cloudConfigRes.getOrNull()
            if (cloudConfig != null) {
                val isFirstGuestMigration = !isSwitchingAuthenticatedUser && previousUid.isBlank()
                val effGemini = cloudConfig.geminiApiKey.ifBlank { if (isFirstGuestMigration) localPrefs.geminiApiKey else "" }
                val effGroq = cloudConfig.groqApiKeys.ifBlank { if (isFirstGuestMigration) localPrefs.groqApiKeys else "" }
                val effOpenRouter = cloudConfig.openRouterApiKey.ifBlank { if (isFirstGuestMigration) localPrefs.openRouterApiKey else "" }
                val effElevenLabs = cloudConfig.elevenLabsApiKey.ifBlank { if (isFirstGuestMigration) localPrefs.elevenLabsApiKey else "" }

                val needsLockMigration = !settingsStore.isVoiceLockV1Migrated()
                val femaleLocked = if (needsLockMigration) true else localPrefs.femaleVoiceLock
                val bnLocked = if (needsLockMigration) true else localPrefs.bengaliOnlyLock
                val resolvedCloudVoice = com.example.core.enforceFemalePreset(
                    com.example.core.resolveVoicePreset(cloudConfig.voicePreset).id,
                    femaleLocked
                )
                val effVoicePreset = if (lastLocalSettingsEditAtMs > 0L) {
                    com.example.core.enforceFemalePreset(localPrefs.voicePreset, femaleLocked)
                } else {
                    resolvedCloudVoice
                }
                val needsBnMigration = !settingsStore.isBnDefaultMigratedV3() || needsLockMigration
                val effLanguageTag = if (needsBnMigration || bnLocked) {
                    "bn-BD"
                } else {
                    cloudConfig.voiceLanguageTag.trim().ifBlank { "bn-BD" }
                }

                settingsStore.applyCloudPreferences(
                    assistantName = cloudConfig.assistantName,
                    personalityId = cloudConfig.personalityId,
                    customPersonalityPrompt = cloudConfig.customPersonalityPrompt,
                    responseStyle = cloudConfig.responseStyle,
                    voicePreset = effVoicePreset,
                    voiceVolumePercent = cloudConfig.voiceVolumePercent,
                    selectedEngineId = cloudConfig.selectedEngineId,
                    openRouterApiKey = effOpenRouter,
                    openRouterModel = cloudConfig.openRouterModel,
                    groqApiKeys = effGroq,
                    geminiApiKey = effGemini,
                    elevenLabsApiKey = effElevenLabs,
                    voiceLanguageTag = effLanguageTag,
                    autoSpeakReplies = cloudConfig.autoSpeakReplies,
                    wakeWordEnabled = cloudConfig.wakeWordEnabled,
                    speechRate = cloudConfig.speechRate.toFloat(),
                    darkTheme = cloudConfig.darkTheme
                )
                if (needsLockMigration) {
                    settingsStore.markVoiceLockV1Migrated()
                }
                if (needsBnMigration) {
                    settingsStore.markBnDefaultMigratedV3()
                }
                if (effGemini != cloudConfig.geminiApiKey ||
                    effGroq != cloudConfig.groqApiKeys ||
                    effOpenRouter != cloudConfig.openRouterApiKey ||
                    effElevenLabs != cloudConfig.elevenLabsApiKey ||
                    effVoicePreset != cloudConfig.voicePreset ||
                    effLanguageTag != cloudConfig.voiceLanguageTag
                ) {
                    repo.saveAssistantConfigVault(currentUserId, settingsStore.preferences.first())
                }
            } else if (cloudConfigRes.isSuccess) {
                if (!settingsStore.isBnDefaultMigratedV3()) {
                    settingsStore.setVoiceLanguage("bn-BD")
                    settingsStore.markBnDefaultMigratedV3()
                }
                if (!settingsStore.isVoiceLockV1Migrated()) {
                    settingsStore.markVoiceLockV1Migrated()
                }
                repo.saveAssistantConfigVault(currentUserId, settingsStore.preferences.first())
            }

            // 3. Migrate unsynced offline-authored memories, workflows & websites if upgrading from guest mode
            if (!isSwitchingAuthenticatedUser) {
                val localMems = localJsonStore.cachedMemories.value.filter {
                    it.id.startsWith("local_") || it.userId == "offline_local_user"
                }
                if (localMems.isNotEmpty()) {
                    val cloudMems = repo.fetchMemoriesOnce(currentUserId).getOrNull().orEmpty()
                    val existingPairs = cloudMems.map { it.title.lowercase() to it.content.lowercase() }.toSet()
                    localMems.forEach { mem ->
                        if ((mem.title.lowercase() to mem.content.lowercase()) !in existingPairs) {
                            repo.addMemory(currentUserId, mem.title, mem.content, mem.category, mem.pinned)
                        }
                    }
                }
                if (!settingsStore.isSampleMemoriesSeededV1()) {
                    val cloudMemsNow = repo.fetchMemoriesOnce(currentUserId).getOrNull().orEmpty()
                    if (cloudMemsNow.isEmpty() && localJsonStore.cachedMemories.value.isEmpty()) {
                        val seeded = localJsonStore.seedBuiltInSampleMemories(currentUserId)
                        seeded.forEach { mem ->
                            repo.addMemory(currentUserId, mem.title, mem.content, mem.category, mem.pinned)
                        }
                    }
                    settingsStore.markSampleMemoriesSeededV1()
                }

                val localWfs = localJsonStore.cachedWorkflows.value.filter {
                    it.id.startsWith("local_") || it.id.startsWith("wf_") || it.userId == "offline_local_user"
                }
                if (localWfs.isNotEmpty()) {
                    val cloudWfs = repo.fetchWorkflowsOnce(currentUserId).getOrNull().orEmpty()
                    val existingWfs = cloudWfs.map { it.name.lowercase() to it.actionType }.toSet()
                    localWfs.forEach { wf ->
                        if ((wf.name.lowercase() to wf.actionType) !in existingWfs) {
                            repo.addWorkflow(
                                currentUserId, wf.name, wf.triggerType, wf.voicePhrase,
                                wf.scheduleTime, wf.actionType, wf.actionParam
                            )
                        }
                    }
                }

                val localSites = localJsonStore.cachedWebsites.value.filter {
                    it.id.startsWith("local_") || it.userId == "offline_local_user"
                }
                if (localSites.isNotEmpty()) {
                    val cloudSites = repo.fetchWebsitesOnce(currentUserId).getOrNull().orEmpty()
                    val existingTitles = cloudSites.map { it.title.lowercase() }.toSet()
                    localSites.forEach { site ->
                        if (site.title.lowercase() !in existingTitles) {
                            repo.saveWebsite(
                                currentUserId, site.title, site.prompt,
                                site.htmlCode, site.cssCode, site.jsCode, site.deployGuide
                            )
                        }
                    }
                }
            }

            // 4. Ensure root user profile doc is up to date
            val currentPrefs = settingsStore.preferences.first()
            repo.ensureUserProfile(currentUserId, displayName, email, currentPrefs.selectedEngine.id)
            _cloudSyncStatus.value = "All data, memories & API keys synced"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Cloud vault sync warning: ${e.message}")
            _cloudSyncStatus.value = "Offline JSON active (will retry sync)"
        }
    }

    private fun startCloudVaultListeners() {
        val repo = repository ?: return
        viewModelScope.launch {
            repo.observePersonalProfileVault(currentUserId)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    Log.w(TAG, "Personal profile vault listener fallback", fsErr ?: error)
                }
                .collect { vault ->
                    if (vault != null) {
                        val incoming = PersonalProfileJson(
                            fullName = vault.fullName,
                            nickname = vault.nickname,
                            dateOfBirth = vault.dateOfBirth,
                            morningRoutine = vault.morningRoutine,
                            afternoonRoutine = vault.afternoonRoutine,
                            nightRoutine = vault.nightRoutine,
                            foodRoutine = vault.foodRoutine,
                            medicineRoutine = vault.medicineRoutine,
                            likes = vault.likes,
                            dislikes = vault.dislikes,
                            extraNotes = vault.extraNotes,
                            updatedAtMs = vault.updatedAtMs
                        )
                        val cur = localJsonStore.personalProfile.value
                        if (incoming != cur && incoming.updatedAtMs > cur.updatedAtMs) {
                            localJsonStore.restorePersonalProfileFromCloud(incoming)
                        }
                    }
                }
        }
        viewModelScope.launch {
            repo.observeAssistantConfigVault(currentUserId)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    Log.w(TAG, "Assistant config vault listener fallback", fsErr ?: error)
                }
                .collect { vault ->
                    if (vault != null) {
                        if (System.currentTimeMillis() - lastLocalSettingsEditAtMs < 60_000L) {
                            return@collect
                        }
                        val cur = settingsStore.preferences.first()
                        val resolvedVaultVoice = com.example.core.enforceFemalePreset(
                            com.example.core.resolveVoicePreset(vault.voicePreset).id,
                            cur.femaleVoiceLock
                        )
                        val resolvedCurVoice = com.example.core.enforceFemalePreset(
                            com.example.core.resolveVoicePreset(cur.voicePreset).id,
                            cur.femaleVoiceLock
                        )
                        val effIncomingLang = if (!settingsStore.isBnDefaultMigratedV3() || cur.bengaliOnlyLock) {
                            "bn-BD"
                        } else {
                            vault.voiceLanguageTag.trim().ifBlank { "bn-BD" }
                        }
                        val changed = vault.assistantName != cur.assistantName ||
                            vault.personalityId != cur.personalityId ||
                            vault.customPersonalityPrompt != cur.customPersonalityPrompt ||
                            vault.responseStyle != cur.responseStyle ||
                            resolvedVaultVoice != resolvedCurVoice ||
                            vault.voiceVolumePercent != cur.voiceVolumePercent ||
                            vault.selectedEngineId != cur.selectedEngine.id ||
                            vault.openRouterApiKey != cur.openRouterApiKey ||
                            vault.openRouterModel != cur.openRouterModel ||
                            vault.groqApiKeys != cur.groqApiKeys ||
                            vault.geminiApiKey != cur.geminiApiKey ||
                            vault.elevenLabsApiKey != cur.elevenLabsApiKey ||
                            effIncomingLang != cur.voiceLanguageTag ||
                            vault.autoSpeakReplies != cur.autoSpeakReplies ||
                            vault.wakeWordEnabled != cur.wakeWordEnabled ||
                            kotlin.math.abs(vault.speechRate.toFloat() - cur.speechRate) > 0.01f ||
                            vault.darkTheme != cur.darkTheme
                        if (changed) {
                            settingsStore.applyCloudPreferences(
                                assistantName = vault.assistantName,
                                personalityId = vault.personalityId,
                                customPersonalityPrompt = vault.customPersonalityPrompt,
                                responseStyle = vault.responseStyle,
                                voicePreset = resolvedVaultVoice,
                                voiceVolumePercent = vault.voiceVolumePercent,
                                selectedEngineId = vault.selectedEngineId,
                                openRouterApiKey = vault.openRouterApiKey,
                                openRouterModel = vault.openRouterModel,
                                groqApiKeys = vault.groqApiKeys,
                                geminiApiKey = vault.geminiApiKey,
                                elevenLabsApiKey = vault.elevenLabsApiKey,
                                voiceLanguageTag = effIncomingLang,
                                autoSpeakReplies = vault.autoSpeakReplies,
                                wakeWordEnabled = vault.wakeWordEnabled,
                                speechRate = vault.speechRate.toFloat(),
                                darkTheme = vault.darkTheme
                            )
                        }
                    }
                }
        }
    }

    fun syncCloudVaultNow() {
        val repo = repository ?: return
        viewModelScope.launch {
            _cloudSyncStatus.value = "Syncing..."
            val pRes = repo.savePersonalProfileVault(currentUserId, localJsonStore.personalProfile.value)
            val cRes = repo.saveAssistantConfigVault(currentUserId, settingsStore.preferences.first())
            if (pRes.isSuccess && cRes.isSuccess) {
                _cloudSyncStatus.value = "All data, memories & API keys synced"
                _actionBanner.value = "Cloud backup synced to your Google account."
            } else {
                _cloudSyncStatus.value = "Saved locally (cloud sync pending)"
                _actionBanner.value = "Saved to device JSON; cloud will sync when online."
            }
        }
    }

    private suspend fun syncSettingsSnapshotToCloud() {
        val repo = repository ?: return
        val latest = settingsStore.preferences.first()
        repo.saveAssistantConfigVault(currentUserId, latest)
            .onSuccess { _cloudSyncStatus.value = "All data, memories & API keys synced" }
    }

    fun getProfileJsonPath(): String = localJsonStore.getProfileFilePath()

    fun getAppCacheJsonPath(): String = localJsonStore.getAppCacheFilePath()

    fun exportFullJsonString(): String = localJsonStore.exportFullJsonString()

    fun importFullJsonString(rawJson: String) {
        viewModelScope.launch {
            localJsonStore.importFullJsonString(rawJson)
                .onSuccess { msg ->
                    repository?.savePersonalProfileVault(currentUserId, localJsonStore.personalProfile.value)
                    _actionBanner.value = msg
                }
                .onFailure { err -> _errorBanner.value = err.localizedMessage ?: "Failed to import JSON." }
        }
    }

    fun savePersonalProfile(profile: PersonalProfileJson) {
        viewModelScope.launch {
            localJsonStore.savePersonalProfile(profile)
            val updated = localJsonStore.personalProfile.value
            if (repository != null) {
                val res = repository.savePersonalProfileVault(currentUserId, updated)
                _actionBanner.value = if (res.isSuccess) {
                    "Personal profile & routines saved to JSON and Google Cloud."
                } else {
                    "Personal profile & routines saved to device JSON."
                }
            } else {
                _actionBanner.value = "Personal profile & routines saved to JSON."
            }
        }
    }

    fun toggleDeepResearch() {
        _deepResearchMode.value = !_deepResearchMode.value
    }

    fun dismissBanner() {
        _actionBanner.value = null
        _errorBanner.value = null
        voiceEngine.clearError()
    }

    fun dismissNewsPanel() {
        _liveNewsArticles.value = emptyList()
    }

    fun openNewsArticleUrl(url: String) {
        if (url.isNotBlank()) {
            systemControl.openWebUrl(url)
        }
    }

    fun openLiveCallScreen() {
        _isLiveCallScreenOpen.value = true
        refreshHudStatus()
    }

    fun minimizeLiveCallScreen() {
        _isLiveCallScreenOpen.value = false
    }

    fun refreshHudStatus(forceHeadlines: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            _batteryPercent.value = systemControl.readBatteryPercent()
        }
        if ((_hudHeadlines.value.isEmpty() || forceHeadlines) &&
            connectivityObserver.checkCurrentConnectivity() &&
            !preferences.value.forceOfflineMode
        ) {
            viewModelScope.launch {
                try {
                    val fresh = openRouterService.fetchTopNewsFast("AI technology Bangladesh world news today")
                    if (fresh.isNotEmpty()) {
                        _hudHeadlines.value = fresh
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    fun toggleLiveCamera() {
        val next = !_isLiveCameraOn.value
        _isLiveCameraOn.value = next
        if (!next) {
            MyraScreenShareService.clearCameraFrame()
        }
    }

    fun setLiveCameraEnabled(enabled: Boolean) {
        _isLiveCameraOn.value = enabled
        if (!enabled) {
            MyraScreenShareService.clearCameraFrame()
        }
    }

    fun switchCameraLens() {
        _isFrontCamera.value = !_isFrontCamera.value
        if (!_isLiveCameraOn.value) {
            _isLiveCameraOn.value = true
        }
    }

    fun startScreenShare(resultCode: Int, data: Intent) {
        MyraScreenShareService.start(appContext, resultCode, data)
    }

    fun stopScreenShare() {
        MyraScreenShareService.stop(appContext)
    }

    fun addDailyTask(title: String) {
        viewModelScope.launch {
            localJsonStore.addDailyTask(title)
        }
    }

    fun toggleDailyTask(taskId: String) {
        viewModelScope.launch {
            localJsonStore.toggleDailyTask(taskId)
        }
    }

    fun deleteDailyTask(taskId: String) {
        viewModelScope.launch {
            localJsonStore.deleteDailyTask(taskId)
        }
    }

    fun updateSoulIdentity(
        assistantName: String,
        personalityId: String,
        customSoulPrompt: String,
        ownerNickname: String
    ) {
        lastLocalSettingsEditAtMs = System.currentTimeMillis()
        viewModelScope.launch {
            val cleanName = assistantName.trim().ifBlank { "MYRA" }
            settingsStore.setAssistantName(cleanName)
            settingsStore.setPersonality(personalityId, customSoulPrompt)
            if (ownerNickname.isNotBlank()) {
                localJsonStore.updateProfileField("nickname", ownerNickname.trim())
                repository?.savePersonalProfileVault(currentUserId, localJsonStore.personalProfile.value)
            }
            syncSettingsSnapshotToCloud()
            _actionBanner.value = "Updated $cleanName Soul & Identity."
        }
    }

    fun toggleVoiceMute() {
        voiceEngine.toggleMute()
    }

    fun endLiveCallSession() {
        activePromptJob?.cancel()
        activePromptJob = null
        _isGenerating.value = false
        _streamingReply.value = ""
        openRouterService.stopElevenLabsPlayback()
        voiceEngine.stopListening()
        _isLiveCameraOn.value = false
        MyraScreenShareService.clearCameraFrame()
        MyraScreenShareService.stop(appContext)
        _isLiveCallScreenOpen.value = false
    }

    fun toggleVoiceListening() {
        val current = voiceStatus.value
        if (isVoiceSessionActive.value ||
            current == VoiceStatus.LISTENING ||
            current == VoiceStatus.WAKE_STANDBY ||
            current == VoiceStatus.SPEAKING
        ) {
            if (_isLiveCallScreenOpen.value) {
                endLiveCallSession()
            } else {
                openLiveCallScreen()
            }
        } else {
            openLiveCallScreen()
            val wake = preferences.value.wakeWordEnabled
            voiceEngine.startListening(
                wakeWordLoop = wake,
                continuousConversation = true
            ) { spokenText ->
                sendPrompt(spokenText, fromVoice = true)
            }
        }
    }

    fun speakText(
        text: String,
        voicePresetOverride: String? = null,
        isPreview: Boolean = false,
        preferFastLocal: Boolean = false
    ) {
        val prefs = preferences.value
        val activePreset = voicePresetOverride?.takeIf { it.isNotBlank() }
            ?: voiceEngine.getLockedVoicePreset().ifBlank { prefs.voicePreset }
        if (!preferFastLocal && prefs.elevenLabsApiKey.isNotBlank() && isOnline.value) {
            viewModelScope.launch {
                voiceEngine.notifyExternalSpeechStarted(text)
                val played = try {
                    openRouterService.speakWithElevenLabs(
                        context = appContext,
                        apiKey = prefs.elevenLabsApiKey,
                        text = text,
                        voicePreset = activePreset,
                        onPlaybackFinished = {
                            voiceEngine.notifyExternalSpeechFinished()
                        }
                    )
                } catch (_: Exception) {
                    false
                }
                if (!played) {
                    speakInSentenceChunks(text, activePreset, isPreview, preferFastLocal)
                }
            }
        } else {
            openRouterService.stopElevenLabsPlayback()
            speakInSentenceChunks(text, activePreset, isPreview, preferFastLocal)
        }
    }

    private fun speakInSentenceChunks(
        text: String,
        voicePreset: String,
        isPreview: Boolean,
        preferFastLocal: Boolean = false
    ) {
        val cleaned = VoiceEngine.sanitizeForNaturalSpeech(text)
        if (cleaned.isBlank()) {
            voiceEngine.speak("", voicePresetOverride = voicePreset, isPreview = isPreview, preferFastLocal = preferFastLocal)
            return
        }
        val chunks = splitIntoSpeechChunks(cleaned)
        if (chunks.size <= 1) {
            voiceEngine.speak(cleaned, voicePresetOverride = voicePreset, isPreview = isPreview, preferFastLocal = preferFastLocal)
        } else {
            chunks.forEachIndexed { idx, chunk ->
                voiceEngine.speakQueued(
                    text = chunk,
                    flush = (idx == 0),
                    voicePresetOverride = voicePreset,
                    isPreview = (isPreview && idx == 0),
                    preferFastLocal = preferFastLocal
                )
            }
        }
    }

    private fun splitIntoSpeechChunks(text: String): List<String> {
        if (text.length <= 75) return listOf(text)
        val out = mutableListOf<String>()
        var cursor = 0
        while (cursor < text.length) {
            val remaining = text.substring(cursor)
            val boundary = findSentenceBoundary(
                remaining,
                minChars = if (out.isEmpty()) 14 else 40,
                allowCommaBreak = out.isEmpty()
            )
            if (boundary > 0) {
                val part = remaining.substring(0, boundary).trim()
                if (part.isNotBlank()) out.add(part)
                cursor += boundary
            } else {
                val tail = remaining.trim()
                if (tail.isNotBlank()) out.add(tail)
                break
            }
        }
        return if (out.isEmpty()) listOf(text) else out
    }

    fun previewVoicePreset(presetId: String) {
        val prefs = preferences.value
        val resolved = com.example.core.resolveVoicePreset(presetId)
        val isEnglish = prefs.voiceLanguageTag.startsWith("en", ignoreCase = true)
        val sampleText = if (isEnglish) {
            "Hi! I'm ${resolved.displayName}, ready to talk with you."
        } else {
            "হ্যালো বস! আমি ${resolved.displayName}, আপনার সাথে কথা বলতে প্রস্তুত।"
        }
        speakText(sampleText, voicePresetOverride = resolved.id, isPreview = true)
    }

    fun stopSpeaking() {
        openRouterService.stopElevenLabsPlayback()
        voiceEngine.stopSpeaking()
    }

    private suspend fun transcribeSpokenWav(wavBytes: ByteArray): String? {
        val prefs = preferences.value
        val onlineNow = connectivityObserver.checkCurrentConnectivity() && !prefs.forceOfflineMode
        if (!onlineNow) return null

        val isBengaliMode = prefs.voiceLanguageTag.startsWith("bn", ignoreCase = true)
        var lastError: Exception? = null

        // For Bengali, Gemini STT writes accurate Bengali Unicode script; only try Groq first for non-Bengali
        if (!isBengaliMode && prefs.selectedEngine == AiEngine.GROQ && prefs.groqApiKeys.isNotBlank()) {
            val groqTranscript = openRouterService.groqTranscribeWav(
                commaSeparatedKeys = prefs.groqApiKeys,
                wavBytes = wavBytes,
                languageTag = prefs.voiceLanguageTag
            )
            if (groqTranscript != null && !GeminiAiService.isLikelyPhoneticBanglish(groqTranscript)) {
                return groqTranscript
            }
        }

        try {
            val geminiText = geminiService.transcribeAudioWav(
                wavBytes = wavBytes,
                languageTag = prefs.voiceLanguageTag
            )
            if (isBengaliMode) {
                if (geminiText.isBlank()) return ""
                if (geminiText.any { it in '\u0980'..'\u09FF' } ||
                    (geminiText.none { it in 'A'..'Z' || it in 'a'..'z' } && geminiText.any { it.isDigit() })
                ) {
                    return geminiText
                }
                return ""
            }
            return if (GeminiAiService.isLikelyPhoneticBanglish(geminiText)) "" else geminiText
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lastError = e
            Log.w(TAG, "Gemini WAV transcription error: ${e.message}")
        }

        if (prefs.groqApiKeys.isNotBlank()) {
            val backupGroq = openRouterService.groqTranscribeWav(
                commaSeparatedKeys = prefs.groqApiKeys,
                wavBytes = wavBytes,
                languageTag = prefs.voiceLanguageTag
            )
            if (!backupGroq.isNullOrBlank() && !GeminiAiService.isLikelyPhoneticBanglish(backupGroq)) {
                if (!isBengaliMode || backupGroq.any { it in '\u0980'..'\u09FF' }) {
                    return backupGroq
                }
            }
        }

        if (lastError != null) {
            throw lastError
        }
        return null
    }

    private suspend fun synthesizeCloudFemaleSpeech(text: String, voicePreset: String): ByteArray? {
        val prefs = preferences.value
        val onlineNow = connectivityObserver.checkCurrentConnectivity() && !prefs.forceOfflineMode
        if (!onlineNow) return null
        return try {
            geminiService.synthesizeFemaleSpeechPcm(
                text = text,
                voicePreset = voicePreset,
                femaleLock = prefs.femaleVoiceLock
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Cloud female TTS synthesis fallback: ${e.message}")
            null
        }
    }

    fun sendPrompt(rawText: String, fromVoice: Boolean = false) {
        val prompt = rawText.trim()
        if (prompt.isEmpty()) {
            if (fromVoice || isVoiceSessionActive.value) {
                voiceEngine.resumeListeningIfSessionActive()
            }
            return
        }
        if (fromVoice && isPureQuietOrListenPhrase(prompt)) {
            val myraBusy = voiceEngine.isSpeakingNow() || _isGenerating.value
            if (myraBusy) {
                activePromptJob?.cancel()
                activePromptJob = null
                _isGenerating.value = false
                _streamingReply.value = ""
                openRouterService.stopElevenLabsPlayback()
                voiceEngine.interruptSpeakingForUser(notifyListener = false)
                voiceEngine.resumeListeningIfSessionActive()
                return
            } else if (isMediaStopOrPauseTrigger(prompt)) {
                val isBnNow = preferences.value.voiceLanguageTag.startsWith("bn", ignoreCase = true) ||
                    prompt.any { it in '\u0980'..'\u09FF' }
                systemControl.controlMediaPlayback("pause")
                if (pcHidController.state.value.isReadyToSend) {
                    pcHidController.sendConsumerCommand("play_pause")
                }
                val pauseMsg = if (isBnNow) "থামিয়ে দিয়েছি।" else "Paused playback."
                _actionBanner.value = "Media Paused"
                viewModelScope.launch {
                    saveAssistantReply(
                        combinedReply = pauseMsg,
                        modeLabel = "voice",
                        modelLabel = "instant-media",
                        fromVoice = true,
                        autoSpeak = preferences.value.autoSpeakReplies,
                        spokenText = pauseMsg,
                        preferFastLocal = true
                    )
                }
                return
            } else {
                voiceEngine.resumeListeningIfSessionActive()
                return
            }
        }
        if (_isGenerating.value) {
            if (fromVoice) {
                activePromptJob?.cancel()
                activePromptJob = null
                openRouterService.stopElevenLabsPlayback()
                voiceEngine.interruptSpeakingForUser(notifyListener = false)
                _isGenerating.value = false
                _streamingReply.value = ""
            } else {
                return
            }
        }

        val prefs = preferences.value
        val profile = localJsonStore.personalProfile.value
        val allMemories = (memoriesState.value as? UiState.Success)?.data.orEmpty()
        val activeMemories = selectRelevantMemories(prompt, allMemories)
        val history = (messagesState.value as? UiState.Success)?.data.orEmpty()
        val deep = _deepResearchMode.value
        val onlineNow = connectivityObserver.checkCurrentConnectivity() && !prefs.forceOfflineMode

        val modeLabel = when {
            !onlineNow || repository == null -> if (fromVoice) "voice" else "chat"
            prefs.selectedEngine == AiEngine.OPEN_ROUTER -> "openrouter"
            prefs.selectedEngine == AiEngine.MARK_HYBRID -> "mark-hybrid"
            deep -> "research"
            fromVoice -> "voice"
            else -> "chat"
        }
        val modelLabel = if (!onlineNow) {
            "offline-json"
        } else {
            when (prefs.selectedEngine) {
                AiEngine.OPEN_ROUTER -> openRouterService.lastOpenRouterModelUsed.ifBlank { prefs.openRouterModel }
                AiEngine.MARK_HYBRID -> if (prefs.openRouterApiKey.isNotBlank()) {
                    "${geminiService.lastActiveGeminiModel} + ${openRouterService.lastOpenRouterModelUsed}"
                } else {
                    geminiService.lastActiveGeminiModel
                }
                AiEngine.GROQ -> openRouterService.lastGroqModelUsed
                AiEngine.GEMINI_AUTO -> geminiService.lastActiveGeminiModel
                AiEngine.GEMINI_HYDROGEN,
                AiEngine.GEMINI_FLASH,
                AiEngine.GEMINI_FLASH_LITE,
                AiEngine.GEMINI_PRO -> prefs.selectedEngine.id
            }
        }

        val nowFormatted = SimpleDateFormat("dd MMMM yyyy, EEEE, hh:mm a", Locale.US).format(Date())
        val personaDirective = prefs.effectivePersonalityDirective()
        val profileContext = profile.toPromptContext()
        val isVoiceSession = fromVoice || isVoiceSessionActive.value
        val needsScreenTree = OfflineAssistantEngine.isScreenAnalysisRequest(prompt) ||
            prompt.lowercase(Locale.ROOT).let { l ->
                l.contains("screen") || l.contains("click") || l.contains("tap") ||
                    l.contains("স্ক্রিন") || l.contains("ক্লিক") || l.contains("ট্যাপ") ||
                    l.contains("উপরে") || l.contains("নিচে") || l.contains("facebook") || l.contains("ফেসবুক")
            }
        val liveScreenContext = if (needsScreenTree && MyraAccessibilityService.isConnected.value) {
            MyraAccessibilityService.buildScreenContextPrompt()
        } else {
            ""
        }
        val isBnLocked = prefs.voiceLanguageTag.startsWith("bn", ignoreCase = true) ||
            prompt.any { it in '\u0980'..'\u09FF' }
        val activeLangTag = if (isBnLocked) "bn-BD" else prefs.voiceLanguageTag
        val sysPrompt = buildString {
            append("You are ${prefs.assistantName}, a warm, lively Android AI voice companion. ")
            append("Current Real Date & Time: $nowFormatted. ")
            append("Personality: $personaDirective Response style: ${prefs.responseStyle}. ")
            if (isBnLocked) {
                append("LANGUAGE LOCK = BANGLADESHI BENGALI (বাংলা): You MUST reply STRICTLY in clear, warm natural Bangladeshi Bengali (বাংলা বর্ণমালা), even if the user mentions English app names or words. NEVER reply in English or Hindi (Devanagari script) unless explicitly asked to translate. ")
            } else {
                append("CRITICAL LANGUAGE RULE: Default language is Bangladeshi Bengali. If the user speaks Bengali (বাংলা) or mixed Bengali+English, ALWAYS reply ONLY in clear natural Bengali (বাংলা বর্ণমালা). NEVER reply in Hindi (Devanagari script). Only reply in English if the user is clearly conversing in pure English. ")
            }
            if (isVoiceSession) {
                append("Keep spoken replies warm, friendly, 1-3 natural sentences, plain text only (no markdown). ")
            }
            appendLine("\nUser Personal Profile & Daily Routines (from device JSON — remember naturally):")
            appendLine(profileContext)
            if (liveScreenContext.isNotBlank()) {
                appendLine("\nLive Active Screen Context (visible on user's phone right now):")
                appendLine(liveScreenContext)
            }
            append("User memories: [${activeMemories.joinToString("; ") { "${it.title}: ${it.content}" }}]")
        }

        activePromptJob = viewModelScope.launch {
            _errorBanner.value = null
            _actionBanner.value = null
            _isGenerating.value = true
            _streamingReply.value = ""

            // Always persist immediately to on-device JSON so offline history works seamlessly
            localJsonStore.addLocalChatMessage(
                userId = currentUserId,
                role = "user",
                content = prompt,
                mode = modeLabel,
                modelUsed = modelLabel
            )
            if (repository != null) {
                launch {
                    repository.addMessage(
                        userId = currentUserId,
                        role = "user",
                        content = prompt,
                        mode = modeLabel,
                        modelUsed = modelLabel
                    )
                }
            }

            try {
                // Live Camera / Screen Share / Daily Task instant voice controls
                val lowerPrompt = prompt.lowercase(Locale.ROOT)
                val isBnPrompt = prefs.voiceLanguageTag.startsWith("bn", ignoreCase = true) ||
                    prompt.any { it in '\u0980'..'\u09FF' }
                if (lowerPrompt.contains("stop camera") || lowerPrompt.contains("ক্যামেরা বন্ধ") || lowerPrompt.contains("লাইভ ক্যামেরা অফ")) {
                    setLiveCameraEnabled(false)
                    val msg = if (isBnPrompt) "লাইভ ক্যামেরা বন্ধ করে দিয়েছি।" else "Live camera stopped."
                    saveAssistantReply(msg, modeLabel, "instant-hud", isVoiceSession, prefs.autoSpeakReplies, msg, preferFastLocal = true)
                    return@launch
                }
                val asksCameraSwitch = lowerPrompt.contains("switch camera") || lowerPrompt.contains("change lens") ||
                    lowerPrompt.contains("rear camera") || lowerPrompt.contains("back camera") ||
                    lowerPrompt.contains("front camera") || lowerPrompt.contains("ক্যামেরা ঘোরাও") ||
                    lowerPrompt.contains("ক্যামেরা সুইচ") || lowerPrompt.contains("সামনের ক্যামেরা") ||
                    lowerPrompt.contains("পেছনের ক্যামেরা")
                val asksSystemCameraApp = lowerPrompt.contains("camera app") || lowerPrompt.contains("ক্যামেরা অ্যাপ")
                val asksLiveCameraOpenOrVision = !asksSystemCameraApp && (
                    lowerPrompt.contains("open live camera") || lowerPrompt.contains("start live camera") ||
                        lowerPrompt.contains("start camera") || lowerPrompt.contains("open camera") ||
                        lowerPrompt.contains("turn on camera") || lowerPrompt.contains("enable camera") ||
                        lowerPrompt.contains("লাইভ ক্যামেরা") || lowerPrompt.contains("ক্যামেরা ওপেন") ||
                        lowerPrompt.contains("ক্যামেরা চালু") || lowerPrompt.contains("ক্যামেরা অন") ||
                        lowerPrompt.contains("ক্যামেরা খোল") || lowerPrompt.contains("ক্যামেরা দিয়ে") ||
                        lowerPrompt.contains("ক্যামেরা দিয়ে") || lowerPrompt.contains("ক্যামেরায়") ||
                        lowerPrompt.contains("ক্যামেরায়") || lowerPrompt.contains("ক্যামেরাতে")
                    )
                val asksToDescribeCameraView = lowerPrompt.contains("কী দেখা") || lowerPrompt.contains("কি দেখা") ||
                    lowerPrompt.contains("বিশ্লেষণ") || lowerPrompt.contains("বিবরণ") ||
                    lowerPrompt.contains("কী আছে") || lowerPrompt.contains("কি আছে") ||
                    lowerPrompt.contains("এটা কী") || lowerPrompt.contains("এটা কি") ||
                    lowerPrompt.contains("দেখে বল") || lowerPrompt.contains("what do you see") ||
                    lowerPrompt.contains("analyze") || lowerPrompt.contains("describe") ||
                    lowerPrompt.contains("what is this")

                if (asksCameraSwitch || asksLiveCameraOpenOrVision) {
                    val hasCamPerm = ContextCompat.checkSelfPermission(
                        appContext,
                        Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!hasCamPerm) {
                        _isLiveCallScreenOpen.value = true
                        val msg = if (isBnPrompt) {
                            "ক্যামেরা চালু করতে ওপরে 'লাইভ ক্যাম' বাটনে ট্যাপ করে Camera পারমিশন দিন, অথবা Settings -> Permissions থেকে Camera অনুমতি চালু করুন।"
                        } else {
                            "Please grant Camera permission by tapping Live Cam above or in Settings -> Permissions."
                        }
                        saveAssistantReply(msg, modeLabel, "instant-hud", isVoiceSession, prefs.autoSpeakReplies, msg, preferFastLocal = true)
                        return@launch
                    }

                    val wantFront = lowerPrompt.contains("front") || lowerPrompt.contains("সামনের")
                    val wantRear = lowerPrompt.contains("rear") || lowerPrompt.contains("back") || lowerPrompt.contains("পেছনের")
                    if (asksCameraSwitch) {
                        _isFrontCamera.value = when {
                            wantFront -> true
                            wantRear -> false
                            else -> !_isFrontCamera.value
                        }
                    } else if (wantFront || wantRear) {
                        _isFrontCamera.value = wantFront
                    } else if (!_isLiveCameraOn.value && asksToDescribeCameraView) {
                        // Default to rear camera when user asks to inspect surroundings/objects
                        _isFrontCamera.value = false
                    }

                    val wasAlreadyOn = _isLiveCameraOn.value
                    _isLiveCallScreenOpen.value = true
                    _isLiveCameraOn.value = true

                    if (asksToDescribeCameraView) {
                        // Wait briefly for CameraX to bind and supply the latest frame if just turned on
                        if (MyraScreenShareService.latestCameraBitmap.value == null) {
                            repeat(18) {
                                if (MyraScreenShareService.latestCameraBitmap.value != null) return@repeat
                                delay(100L)
                            }
                        }
                        if (MyraScreenShareService.latestCameraBitmap.value != null) {
                            // Fall through to streamGeminiWithLiveFrame so MYRA analyzes and speaks what she sees
                        } else {
                            val msg = if (isBnPrompt) {
                                "লাইভ ক্যামেরা চালু করেছি। আরেকটু ধরে রাখুন এবং আবার জিজ্ঞেস করুন, আমি দেখে বলে দেব।"
                            } else {
                                "Live camera is starting up — hold steady and ask me again in a second."
                            }
                            saveAssistantReply(msg, modeLabel, "instant-hud", isVoiceSession, prefs.autoSpeakReplies, msg, preferFastLocal = true)
                            return@launch
                        }
                    } else {
                        val lensName = if (_isFrontCamera.value) {
                            if (isBnPrompt) "সামনের ক্যামেরা" else "Front camera"
                        } else {
                            if (isBnPrompt) "পেছনের ক্যামেরা" else "Rear camera"
                        }
                        val msg = if (isBnPrompt) {
                            if (wasAlreadyOn && !asksCameraSwitch) {
                                "লাইভ ক্যামেরা চালু আছে! ক্যামেরায় যা দেখাতে চান তা জিজ্ঞেস করুন, আমি বিশ্লেষণ করে দেব।"
                            } else {
                                "$lensName চালু করেছি! এখন ক্যামেরার সামনে যা রাখবেন বা জিজ্ঞেস করবেন, আমি তা বিশ্লেষণ করে বলে দেব।"
                            }
                        } else {
                            "$lensName is live now — ask me anything about what you show me."
                        }
                        saveAssistantReply(msg, modeLabel, "instant-hud", isVoiceSession, prefs.autoSpeakReplies, msg, preferFastLocal = true)
                        return@launch
                    }
                }
                if (lowerPrompt.contains("stop screen share") || lowerPrompt.contains("stop sharing") ||
                    lowerPrompt.contains("স্ক্রিন শেয়ার বন্ধ") || lowerPrompt.contains("স্ক্রিন শেয়ার বন্ধ")
                ) {
                    stopScreenShare()
                    val msg = if (isBnPrompt) "স্ক্রিন শেয়ার বন্ধ করেছি।" else "Screen share stopped."
                    saveAssistantReply(msg, modeLabel, "instant-hud", isVoiceSession, prefs.autoSpeakReplies, msg, preferFastLocal = true)
                    return@launch
                }
                val addTaskMatch = Regex("(?i)^(?:add task|new task|today task|টাস্ক যোগ করো|কাজ যোগ করো|আজকের টাস্ক)[:\\s-]+(.+)$")
                    .find(prompt.trim())
                if (addTaskMatch != null) {
                    val taskTitle = addTaskMatch.groupValues[1].trim()
                    if (taskTitle.isNotBlank()) {
                        localJsonStore.addDailyTask(taskTitle)
                        val msg = if (isBnPrompt) "আজকের টাস্কে '$taskTitle' যোগ করেছি।" else "Added '$taskTitle' to Today Tasks."
                        saveAssistantReply(msg, modeLabel, "instant-hud", isVoiceSession, prefs.autoSpeakReplies, msg, preferFastLocal = true)
                        return@launch
                    }
                }

                // Fast zero-latency device navigation, scroll, click, YouTube, IR & remote phone commands
                val quickActionResult = offlineEngine.tryQuickDeviceCommand(
                    prompt = prompt,
                    assistantName = prefs.assistantName,
                    isBengali = isBnPrompt,
                    profile = profile
                )
                if (quickActionResult != null) {
                    if (quickActionResult.executedActionNote != null) {
                        _actionBanner.value = quickActionResult.executedActionNote
                    }
                    val combinedQuick = if (quickActionResult.executedActionNote != null) {
                        "⚡ ${quickActionResult.executedActionNote}\n\n${quickActionResult.replyText}"
                    } else {
                        quickActionResult.replyText
                    }
                    saveAssistantReply(
                        combinedReply = combinedQuick,
                        modeLabel = modeLabel,
                        modelLabel = "instant-action",
                        fromVoice = isVoiceSession,
                        autoSpeak = prefs.autoSpeakReplies,
                        spokenText = quickActionResult.replyText,
                        preferFastLocal = true
                    )
                    return@launch
                }

                // Fast Live Top Headlines & AI News with Instant Information Panel Overlay
                val newsTopic = OfflineAssistantEngine.extractNewsTopicIfRequested(prompt)
                if (newsTopic != null && onlineNow) {
                    val isBengaliPrompt = prefs.voiceLanguageTag.startsWith("bn") || prompt.any { it in '\u0980'..'\u09FF' }
                    val articles = openRouterService.fetchTopNewsFast(newsTopic)
                    if (articles.isNotEmpty()) {
                        _hudHeadlines.value = articles
                        _liveNewsTitle.value = if (newsTopic.startsWith("AI", ignoreCase = true)) {
                            "Top AI News Headlines"
                        } else {
                            "Top Live Headlines"
                        }
                        _liveNewsArticles.value = articles

                        val summaryText = try {
                            when (prefs.selectedEngine) {
                                AiEngine.GROQ -> openRouterService.groqChatCompletion(
                                    commaSeparatedKeys = prefs.groqApiKeys,
                                    systemPrompt = sysPrompt,
                                    userMessage = "Summarize these live news headlines naturally in 3 short sentences (${if (isBengaliPrompt) "Bengali" else "English"}): ${articles.take(4).joinToString(" | ") { it.title }}",
                                    history = emptyList()
                                )
                                AiEngine.OPEN_ROUTER -> openRouterService.chatCompletion(
                                    apiKey = prefs.openRouterApiKey,
                                    model = prefs.openRouterModel,
                                    systemPrompt = sysPrompt,
                                    userMessage = "Summarize these live news headlines naturally in 3 short sentences (${if (isBengaliPrompt) "Bengali" else "English"}): ${articles.take(4).joinToString(" | ") { it.title }}",
                                    history = emptyList()
                                )
                                else -> geminiService.summarizeTopNewsForVoice(
                                    articles = articles,
                                    userPrompt = prompt,
                                    assistantName = prefs.assistantName,
                                    isBengali = isBengaliPrompt,
                                    preferredEngine = prefs.selectedEngine
                                )
                            }
                        } catch (_: Exception) {
                            if (isBengaliPrompt) {
                                "আজকের প্রধান খবরগুলো স্ক্রিনে দেখানো হলো: ${articles.take(3).joinToString("। ") { it.title }}।"
                            } else {
                                "Here are today's top headlines: ${articles.take(3).joinToString(". ") { it.title }}."
                            }
                        }

                        val markdownHistory = buildString {
                            appendLine(summaryText)
                            appendLine()
                            articles.take(4).forEachIndexed { idx, a ->
                                appendLine("${idx + 1}. ${a.title} (${a.source})")
                            }
                        }.trim()

                        _actionBanner.value = "Loaded ${articles.size} live headlines"
                        saveAssistantReply(
                            combinedReply = markdownHistory,
                            modeLabel = "news",
                            modelLabel = modelLabel,
                            fromVoice = isVoiceSession,
                            autoSpeak = prefs.autoSpeakReplies,
                            spokenText = summaryText
                        )
                        return@launch
                    }
                }

                // Direct Live Screen Analysis (voice or chat) when user asks what's on screen
                if (OfflineAssistantEngine.isScreenAnalysisRequest(prompt)) {
                    MyraAccessibilityService.refreshSnapshot()
                    val snap = MyraAccessibilityService.latestSnapshot.value
                    val isBengaliPrompt = prefs.voiceLanguageTag.startsWith("bn") || prompt.any { it in '\u0980'..'\u09FF' }
                    if (!onlineNow || snap == null || (snap.extractedText.isBlank() && snap.clickableElements.isEmpty())) {
                        val offlineScreen = offlineEngine.buildOfflineScreenAnalysisReply(
                            isBengali = isBengaliPrompt,
                            userName = profile.nickname.ifBlank { profile.fullName }.ifBlank { if (isBengaliPrompt) "বস" else "there" }
                        )
                        if (offlineScreen.executedActionNote != null) {
                            _actionBanner.value = offlineScreen.executedActionNote
                        }
                        saveAssistantReply(
                            combinedReply = offlineScreen.replyText,
                            modeLabel = modeLabel,
                            modelLabel = if (onlineNow) "screen-reader" else "offline-screen",
                            fromVoice = isVoiceSession,
                            autoSpeak = prefs.autoSpeakReplies,
                            spokenText = offlineScreen.replyText
                        )
                        return@launch
                    }

                    val analysisText = when (prefs.selectedEngine) {
                        AiEngine.GROQ -> openRouterService.groqChatCompletion(
                            commaSeparatedKeys = prefs.groqApiKeys,
                            systemPrompt = sysPrompt,
                            userMessage = "Analyze the active screen right now based on the Live Active Screen Context and answer: $prompt",
                            history = emptyList()
                        )
                        AiEngine.OPEN_ROUTER -> openRouterService.chatCompletion(
                            apiKey = prefs.openRouterApiKey,
                            model = prefs.openRouterModel,
                            systemPrompt = sysPrompt,
                            userMessage = "Analyze the active screen right now based on the Live Active Screen Context and answer: $prompt",
                            history = emptyList()
                        )
                        else -> geminiService.analyzeScreenTree(
                            appLabel = snap.appLabel,
                            packageName = snap.packageName,
                            windowTitle = snap.windowTitle,
                            extractedText = snap.extractedText,
                            clickables = snap.clickableElements,
                            question = prompt,
                            voiceFriendly = isVoiceSession,
                            preferredEngine = prefs.selectedEngine
                        )
                    }
                    _actionBanner.value = "Screen Analyzed: ${snap.appLabel}"
                    saveAssistantReply(
                        combinedReply = "👁️ Screen Analysis (${snap.appLabel})\n\n$analysisText",
                        modeLabel = modeLabel,
                        modelLabel = modelLabel,
                        fromVoice = isVoiceSession,
                        autoSpeak = prefs.autoSpeakReplies,
                        spokenText = analysisText
                    )
                    return@launch
                }

                if (!onlineNow) {
                    val offlineResult = offlineEngine.generateOfflineResponse(
                        prompt = prompt,
                        assistantName = prefs.assistantName,
                        profile = profile,
                        memories = activeMemories,
                        languageTag = prefs.voiceLanguageTag
                    )
                    if (offlineResult.executedActionNote != null) {
                        _actionBanner.value = offlineResult.executedActionNote
                    }
                    offlineResult.profileFieldUpdate?.let { (field, value) ->
                        if (localJsonStore.updateProfileField(field, value)) {
                            repository?.let { repo ->
                                launch { repo.savePersonalProfileVault(currentUserId, localJsonStore.personalProfile.value) }
                            }
                        }
                    }
                    offlineResult.memoryToSave?.let { (t, c) ->
                        localJsonStore.addLocalMemory(currentUserId, t, c, "fact", pinned = true)
                        if (repository != null) {
                            launch { repository.addMemory(currentUserId, t, c, "fact", true) }
                        }
                    }
                    val finalReply = if (offlineResult.executedActionNote != null) {
                        "⚡ ${offlineResult.executedActionNote}\n\n${offlineResult.replyText}"
                    } else {
                        offlineResult.replyText
                    }
                    saveAssistantReply(
                        finalReply,
                        modeLabel,
                        "offline-json",
                        isVoiceSession,
                        prefs.autoSpeakReplies,
                        offlineResult.replyText,
                        preferFastLocal = true
                    )
                    return@launch
                }

                val shouldDetectCommand = (prefs.selectedEngine.usesGeminiVoice ||
                    (prefs.selectedEngine == AiEngine.OPEN_ROUTER && prefs.openRouterApiKey.isNotBlank())) &&
                    looksLikeActionOrMemoryPrompt(prompt)
                val commandOutcome = if (shouldDetectCommand) {
                    tryDetectAndRunCommand(prompt, activeMemories, profileContext, liveScreenContext, prefs.selectedEngine)
                } else {
                    null
                }
                val actionNote = commandOutcome?.first
                val instantActionReply = commandOutcome?.second
                if (actionNote != null && !instantActionReply.isNullOrBlank()) {
                    saveAssistantReply(
                        combinedReply = "⚡ $actionNote\n\n$instantActionReply",
                        modeLabel = modeLabel,
                        modelLabel = modelLabel,
                        fromVoice = isVoiceSession,
                        autoSpeak = prefs.autoSpeakReplies,
                        spokenText = instantActionReply,
                        preferFastLocal = true
                    )
                    return@launch
                }

                // Real-Time Web Grounding (Mark-XXXIX-OR) for live factual questions
                val liveWebContext = if (onlineNow && looksLikeLiveInfoQuestion(prompt)) {
                    openRouterService.fetchLiveGroundContext(prompt)
                } else {
                    ""
                }
                val groundedSysPrompt = if (liveWebContext.isNotBlank()) {
                    "$sysPrompt\n\nLive Web Grounding Context (verified real-time snippets — use for accurate answers):\n$liveWebContext"
                } else {
                    sysPrompt
                }
                val groundedUserPrompt = buildString {
                    append(prompt)
                    if (actionNote != null) {
                        append("\n[System executed action: $actionNote]")
                    }
                    if (liveWebContext.isNotBlank()) {
                        append("\n[Live Web Facts:\n$liveWebContext]")
                    }
                }

                // Attach Live Camera or Live Screen Share frame when active for real-time multimodal perception!
                val liveCamBmp = if (_isLiveCameraOn.value) MyraScreenShareService.latestCameraBitmap.value else null
                val liveScreenBmp = if (MyraScreenShareService.isScreenSharing.value) MyraScreenShareService.latestScreenBitmap.value else null
                val asksAboutScreenExplicitly = OfflineAssistantEngine.isScreenAnalysisRequest(prompt) ||
                    prompt.lowercase(Locale.ROOT).let { it.contains("screen") || it.contains("স্ক্রিন") }
                val activeVisualFeed: Pair<Bitmap, String>? = when {
                    asksAboutScreenExplicitly && liveScreenBmp != null ->
                        liveScreenBmp to "Live Phone Screen Share"
                    liveCamBmp != null ->
                        liveCamBmp to if (_isFrontCamera.value) "Live Front Camera" else "Live Rear Camera"
                    liveScreenBmp != null ->
                        liveScreenBmp to "Live Phone Screen Share"
                    else -> null
                }

                var streamedVoiceAudioStarted = false
                val canStreamVoiceTts = isVoiceSession && prefs.autoSpeakReplies && prefs.elevenLabsApiKey.isBlank()

                val finalResponse = if (activeVisualFeed != null) {
                    val (feedBitmap, feedLabel) = activeVisualFeed
                    _actionBanner.value = "Visual Feed: $feedLabel"
                    when {
                        prefs.selectedEngine == AiEngine.GROQ && prefs.groqApiKeys.isNotBlank() -> try {
                            openRouterService.groqVisionCompletion(
                                commaSeparatedKeys = prefs.groqApiKeys,
                                systemPrompt = "$groundedSysPrompt\nAttached Visual Feed: $feedLabel. Describe what you directly see in natural spoken sentences.",
                                userMessage = prompt,
                                imageBitmap = feedBitmap
                            )
                        } catch (_: Exception) {
                            streamGeminiWithLiveFrame(
                                prompt = groundedUserPrompt,
                                bitmap = feedBitmap,
                                feedLabel = feedLabel,
                                history = history,
                                memories = activeMemories,
                                usePro = false,
                                prefs = prefs,
                                personaDirective = personaDirective,
                                profileContext = profileContext,
                                isVoiceSession = isVoiceSession,
                                liveScreenContext = liveScreenContext,
                                streamVoiceTts = canStreamVoiceTts,
                                onVoiceTtsStarted = { streamedVoiceAudioStarted = true }
                            )
                        }
                        prefs.selectedEngine == AiEngine.OPEN_ROUTER && prefs.openRouterApiKey.isNotBlank() -> try {
                            openRouterService.openRouterVisionCompletion(
                                apiKey = prefs.openRouterApiKey,
                                preferredModel = prefs.openRouterModel,
                                systemPrompt = "$groundedSysPrompt\nAttached Visual Feed: $feedLabel. Describe what you directly see in natural spoken sentences.",
                                userMessage = prompt,
                                imageBitmap = feedBitmap
                            )
                        } catch (_: Exception) {
                            streamGeminiWithLiveFrame(
                                prompt = groundedUserPrompt,
                                bitmap = feedBitmap,
                                feedLabel = feedLabel,
                                history = history,
                                memories = activeMemories,
                                usePro = false,
                                prefs = prefs,
                                personaDirective = personaDirective,
                                profileContext = profileContext,
                                isVoiceSession = isVoiceSession,
                                liveScreenContext = liveScreenContext,
                                streamVoiceTts = canStreamVoiceTts,
                                onVoiceTtsStarted = { streamedVoiceAudioStarted = true }
                            )
                        }
                        else -> try {
                            streamGeminiWithLiveFrame(
                                prompt = groundedUserPrompt,
                                bitmap = feedBitmap,
                                feedLabel = feedLabel,
                                history = history,
                                memories = activeMemories,
                                usePro = prefs.selectedEngine == AiEngine.GEMINI_PRO,
                                prefs = prefs,
                                personaDirective = personaDirective,
                                profileContext = profileContext,
                                isVoiceSession = isVoiceSession,
                                liveScreenContext = liveScreenContext,
                                streamVoiceTts = canStreamVoiceTts,
                                onVoiceTtsStarted = { streamedVoiceAudioStarted = true }
                            )
                        } catch (visionErr: Exception) {
                            if (prefs.selectedEngine.isMarkHybrid && prefs.openRouterApiKey.isNotBlank()) {
                                openRouterService.openRouterVisionCompletion(
                                    apiKey = prefs.openRouterApiKey,
                                    preferredModel = prefs.openRouterModel,
                                    systemPrompt = "$groundedSysPrompt\nAttached Visual Feed: $feedLabel. Describe what you directly see in natural spoken sentences.",
                                    userMessage = prompt,
                                    imageBitmap = feedBitmap
                                )
                            } else {
                                throw visionErr
                            }
                        }
                    }
                } else {
                    when (prefs.selectedEngine) {
                        AiEngine.OPEN_ROUTER -> streamOpenRouterWithVoiceTts(
                            apiKey = prefs.openRouterApiKey,
                            model = prefs.openRouterModel,
                            systemPrompt = groundedSysPrompt,
                            userMessage = groundedUserPrompt,
                            history = history,
                            maxTokens = if (isVoiceSession) 360 else null,
                            streamVoiceTts = canStreamVoiceTts,
                            onVoiceTtsStarted = { streamedVoiceAudioStarted = true }
                        )
                        AiEngine.MARK_HYBRID -> {
                            val openRouterReady = prefs.openRouterApiKey.isNotBlank()
                            if (openRouterReady) {
                                try {
                                    streamOpenRouterWithVoiceTts(
                                        apiKey = prefs.openRouterApiKey,
                                        model = prefs.openRouterModel,
                                        systemPrompt = groundedSysPrompt,
                                        userMessage = groundedUserPrompt,
                                        history = history,
                                        maxTokens = if (isVoiceSession) 360 else null,
                                        streamVoiceTts = canStreamVoiceTts,
                                        onVoiceTtsStarted = { streamedVoiceAudioStarted = true }
                                    )
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (orErr: Exception) {
                                    Log.w(TAG, "Mark Hybrid OpenRouter stream fallback to Gemini: ${orErr.message}")
                                    streamGeminiTextWithVoiceTts(
                                        prompt = groundedUserPrompt,
                                        history = history,
                                        memories = activeMemories,
                                        deepResearch = deep,
                                        usePro = false,
                                        prefs = prefs,
                                        personaDirective = personaDirective,
                                        profileContext = profileContext,
                                        isVoiceSession = isVoiceSession,
                                        liveScreenContext = liveScreenContext,
                                        activeLangTag = activeLangTag,
                                        streamVoiceTts = canStreamVoiceTts && !streamedVoiceAudioStarted,
                                        onVoiceTtsStarted = { streamedVoiceAudioStarted = true }
                                    )
                                }
                            } else {
                                streamGeminiTextWithVoiceTts(
                                    prompt = groundedUserPrompt,
                                    history = history,
                                    memories = activeMemories,
                                    deepResearch = deep,
                                    usePro = false,
                                    prefs = prefs,
                                    personaDirective = personaDirective,
                                    profileContext = profileContext,
                                    isVoiceSession = isVoiceSession,
                                    liveScreenContext = liveScreenContext,
                                    activeLangTag = activeLangTag,
                                    streamVoiceTts = canStreamVoiceTts,
                                    onVoiceTtsStarted = { streamedVoiceAudioStarted = true }
                                )
                            }
                        }
                        AiEngine.GROQ -> openRouterService.groqChatCompletion(
                            commaSeparatedKeys = prefs.groqApiKeys,
                            systemPrompt = groundedSysPrompt,
                            userMessage = groundedUserPrompt,
                            history = history,
                            maxTokens = if (isVoiceSession) 340 else null
                        )
                        else -> streamGeminiTextWithVoiceTts(
                            prompt = groundedUserPrompt,
                            history = history,
                            memories = activeMemories,
                            deepResearch = deep,
                            usePro = prefs.selectedEngine == AiEngine.GEMINI_PRO,
                            prefs = prefs,
                            personaDirective = personaDirective,
                            profileContext = profileContext,
                            isVoiceSession = isVoiceSession,
                            liveScreenContext = liveScreenContext,
                            activeLangTag = activeLangTag,
                            streamVoiceTts = canStreamVoiceTts,
                            onVoiceTtsStarted = { streamedVoiceAudioStarted = true }
                        )
                    }
                }

                val combinedReply = if (actionNote != null) {
                    "⚡ $actionNote\n\n$finalResponse"
                } else {
                    finalResponse
                }
                saveAssistantReply(
                    combinedReply = combinedReply,
                    modeLabel = modeLabel,
                    modelLabel = if (activeVisualFeed != null) "live-vision" else modelLabel,
                    fromVoice = isVoiceSession,
                    autoSpeak = prefs.autoSpeakReplies && !streamedVoiceAudioStarted,
                    spokenText = finalResponse
                )
                captureConversationMemoryInBackground(
                    userPrompt = prompt,
                    assistantReply = finalResponse,
                    existingMemories = activeMemories,
                    onlineNow = onlineNow,
                    prefs = prefs
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val errLower = e.message.orEmpty().lowercase()
                val isNetworkProblem = !connectivityObserver.checkCurrentConnectivity() ||
                    e is IOException ||
                    e is UnknownHostException ||
                    errLower.contains("unable to resolve host") ||
                    errLower.contains("network")
                val isQuotaOrRateLimit = errLower.contains("429") ||
                    errLower.contains("quota") ||
                    errLower.contains("rate limit") ||
                    errLower.contains("rate-limit") ||
                    errLower.contains("limit exceeded") ||
                    errLower.contains("retry in") ||
                    errLower.contains("resource_exhausted")
                val isServerBusy = isQuotaOrRateLimit ||
                    errLower.contains("503") ||
                    errLower.contains("high demand") ||
                    errLower.contains("overloaded") ||
                    errLower.contains("temporarily unavailable")

                val isKeyAuthFailure = errLower.contains("401") ||
                    errLower.contains("invalid_api_key") ||
                    errLower.contains("api key")
                val canTryCloudFailover = !isNetworkProblem && (isServerBusy || prefs.selectedEngine == AiEngine.GROQ || prefs.selectedEngine == AiEngine.OPEN_ROUTER || prefs.selectedEngine.isMarkHybrid)

                // Seamless bidirectional failover: Gemini <-> Groq / OpenRouter
                if (canTryCloudFailover) {
                    val backupReply = try {
                        if (prefs.selectedEngine.isGemini || prefs.selectedEngine.isMarkHybrid) {
                            when {
                                prefs.groqApiKeys.isNotBlank() -> openRouterService.groqChatCompletion(
                                    commaSeparatedKeys = prefs.groqApiKeys,
                                    systemPrompt = sysPrompt,
                                    userMessage = prompt,
                                    history = history
                                )
                                prefs.openRouterApiKey.isNotBlank() -> openRouterService.chatCompletion(
                                    apiKey = prefs.openRouterApiKey,
                                    model = prefs.openRouterModel,
                                    systemPrompt = sysPrompt,
                                    userMessage = prompt,
                                    history = history
                                )
                                else -> null
                            }
                        } else {
                            var geminiBackupChunk = ""
                            geminiService.streamConversation(
                                prompt = prompt,
                                history = history,
                                memories = activeMemories,
                                deepResearch = deep,
                                useProModel = false,
                                assistantName = prefs.assistantName,
                                personalityDirective = personaDirective,
                                responseStyle = prefs.responseStyle,
                                personalProfileContext = profileContext,
                                isVoiceMode = isVoiceSession,
                                screenContext = liveScreenContext,
                                preferredEngine = AiEngine.GEMINI_AUTO,
                                preferredLanguageTag = activeLangTag
                            ).collect { partial ->
                                geminiBackupChunk = partial
                                _streamingReply.value = partial
                            }
                            geminiBackupChunk.ifBlank { null }
                        }
                    } catch (_: Exception) {
                        null
                    }
                    if (!backupReply.isNullOrBlank()) {
                        _actionBanner.value = when {
                            prefs.selectedEngine == AiEngine.GROQ && isKeyAuthFailure ->
                                "Groq key error (check Settings) — auto-switched to Gemini AI."
                            prefs.selectedEngine == AiEngine.GROQ ->
                                "Groq unavailable — auto-switched to Gemini AI."
                            else -> "Switched to backup AI engine smoothly."
                        }
                        saveAssistantReply(
                            combinedReply = backupReply,
                            modeLabel = modeLabel,
                            modelLabel = if (prefs.selectedEngine.isGemini) "backup-cloud" else geminiService.lastActiveGeminiModel,
                            fromVoice = isVoiceSession,
                            autoSpeak = prefs.autoSpeakReplies,
                            spokenText = backupReply
                        )
                        return@launch
                    }
                }

                if (isNetworkProblem || isServerBusy) {
                    val offlineResult = offlineEngine.generateOfflineResponse(
                        prompt = prompt,
                        assistantName = prefs.assistantName,
                        profile = profile,
                        memories = activeMemories,
                        languageTag = prefs.voiceLanguageTag
                    )
                    _actionBanner.value = offlineResult.executedActionNote ?: when {
                        isQuotaOrRateLimit && prefs.selectedEngine == AiEngine.GROQ ->
                            "Groq rate limit reached right now — replied via Local Vault."
                        isQuotaOrRateLimit ->
                            "Gemini free-tier quota limit reached (wait ~35s or add Groq key in Settings) — replied via Local Vault."
                        isServerBusy && prefs.selectedEngine == AiEngine.GROQ ->
                            "Groq server busy right now — replied via Local Vault."
                        isServerBusy -> "Cloud AI busy right now — replied from local JSON vault."
                        else -> null
                    }
                    saveAssistantReply(
                        combinedReply = offlineResult.replyText,
                        modeLabel = modeLabel,
                        modelLabel = "offline-json",
                        fromVoice = isVoiceSession,
                        autoSpeak = prefs.autoSpeakReplies,
                        spokenText = offlineResult.replyText
                    )
                } else {
                    Log.e(TAG, "AI generation failed", e)
                    _errorBanner.value = e.localizedMessage?.take(220) ?: "Failed to generate AI response."
                    if (isVoiceSession) {
                        voiceEngine.resumeListeningIfSessionActive()
                    }
                }
            } finally {
                if (activePromptJob == coroutineContext[Job]) {
                    _isGenerating.value = false
                    _streamingReply.value = ""
                }
            }
        }
    }

    private suspend fun saveAssistantReply(
        combinedReply: String,
        modeLabel: String,
        modelLabel: String,
        fromVoice: Boolean,
        autoSpeak: Boolean,
        spokenText: String,
        preferFastLocal: Boolean = false
    ) {
        localJsonStore.addLocalChatMessage(
            userId = currentUserId,
            role = "assistant",
            content = combinedReply,
            mode = modeLabel,
            modelUsed = modelLabel
        )
        if (repository != null) {
            viewModelScope.launch {
                repository.addMessage(
                    userId = currentUserId,
                    role = "assistant",
                    content = combinedReply,
                    mode = modeLabel,
                    modelUsed = modelLabel
                )
            }
        }
        _streamingReply.value = ""
        if (autoSpeak && (fromVoice || isVoiceSessionActive.value)) {
            speakText(spokenText, preferFastLocal = preferFastLocal)
        } else if (fromVoice || isVoiceSessionActive.value) {
            voiceEngine.resumeListeningIfSessionActive()
        }
    }

    private suspend fun streamGeminiWithLiveFrame(
        prompt: String,
        bitmap: Bitmap,
        feedLabel: String,
        history: List<ChatMessage>,
        memories: List<AiMemory>,
        usePro: Boolean,
        prefs: MyraPreferences,
        personaDirective: String,
        profileContext: String,
        isVoiceSession: Boolean,
        liveScreenContext: String,
        streamVoiceTts: Boolean = false,
        onVoiceTtsStarted: () -> Unit = {}
    ): String {
        var lastChunk = ""
        var spokenCursor = 0
        var startedTts = false
        geminiService.streamConversationWithImage(
            prompt = prompt,
            imageBitmap = bitmap,
            imageSourceLabel = feedLabel,
            history = history,
            memories = memories,
            useProModel = usePro,
            assistantName = prefs.assistantName,
            personalityDirective = personaDirective,
            responseStyle = prefs.responseStyle,
            personalProfileContext = profileContext,
            isVoiceMode = isVoiceSession,
            screenContext = liveScreenContext,
            preferredEngine = prefs.selectedEngine,
            preferredLanguageTag = if (prefs.voiceLanguageTag.startsWith("bn", ignoreCase = true) || prompt.any { it in '\u0980'..'\u09FF' }) "bn-BD" else prefs.voiceLanguageTag
        ).collect { partial ->
            lastChunk = partial
            _streamingReply.value = partial
            if (streamVoiceTts) {
                val pending = partial.substring(spokenCursor)
                val boundary = findSentenceBoundary(
                    pending,
                    minChars = if (!startedTts) 8 else 32,
                    allowCommaBreak = !startedTts
                )
                if (boundary > 0) {
                    val sentence = pending.substring(0, boundary).trim()
                    spokenCursor += boundary
                    if (sentence.any { it.isLetterOrDigit() }) {
                        voiceEngine.speakQueued(sentence, flush = !startedTts)
                        if (!startedTts) {
                            startedTts = true
                            onVoiceTtsStarted()
                        }
                    }
                }
            }
        }
        if (streamVoiceTts && spokenCursor < lastChunk.length) {
            val tail = lastChunk.substring(spokenCursor).trim()
            if (tail.any { it.isLetterOrDigit() }) {
                voiceEngine.speakQueued(tail, flush = !startedTts)
                if (!startedTts) {
                    startedTts = true
                    onVoiceTtsStarted()
                }
            }
        }
        return lastChunk
    }

    private suspend fun streamGeminiTextWithVoiceTts(
        prompt: String,
        history: List<ChatMessage>,
        memories: List<AiMemory>,
        deepResearch: Boolean,
        usePro: Boolean,
        prefs: MyraPreferences,
        personaDirective: String,
        profileContext: String,
        isVoiceSession: Boolean,
        liveScreenContext: String,
        activeLangTag: String,
        streamVoiceTts: Boolean,
        onVoiceTtsStarted: () -> Unit
    ): String {
        var lastChunk = ""
        var spokenCursor = 0
        var startedTts = false
        geminiService.streamConversation(
            prompt = prompt,
            history = history,
            memories = memories,
            deepResearch = deepResearch,
            useProModel = usePro,
            assistantName = prefs.assistantName,
            personalityDirective = personaDirective,
            responseStyle = prefs.responseStyle,
            personalProfileContext = profileContext,
            isVoiceMode = isVoiceSession,
            screenContext = liveScreenContext,
            preferredEngine = prefs.selectedEngine,
            preferredLanguageTag = activeLangTag
        ).collect { partial ->
            lastChunk = partial
            _streamingReply.value = partial
            if (streamVoiceTts) {
                val pending = partial.substring(spokenCursor)
                val boundary = findSentenceBoundary(
                    pending,
                    minChars = if (!startedTts) 8 else 30,
                    allowCommaBreak = !startedTts
                )
                if (boundary > 0) {
                    val sentence = pending.substring(0, boundary).trim()
                    spokenCursor += boundary
                    if (sentence.any { it.isLetterOrDigit() }) {
                        voiceEngine.speakQueued(sentence, flush = !startedTts)
                        if (!startedTts) {
                            startedTts = true
                            onVoiceTtsStarted()
                        }
                    }
                }
            }
        }
        if (streamVoiceTts && spokenCursor < lastChunk.length) {
            val tail = lastChunk.substring(spokenCursor).trim()
            if (tail.any { it.isLetterOrDigit() }) {
                voiceEngine.speakQueued(tail, flush = !startedTts)
                if (!startedTts) {
                    startedTts = true
                    onVoiceTtsStarted()
                }
            }
        }
        return lastChunk
    }

    private suspend fun streamOpenRouterWithVoiceTts(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userMessage: String,
        history: List<ChatMessage>,
        maxTokens: Int?,
        streamVoiceTts: Boolean,
        onVoiceTtsStarted: () -> Unit
    ): String {
        var lastChunk = ""
        var spokenCursor = 0
        var startedTts = false
        openRouterService.streamChatCompletion(
            apiKey = apiKey,
            model = model,
            systemPrompt = systemPrompt,
            userMessage = userMessage,
            history = history,
            maxTokens = maxTokens
        ).collect { partial ->
            lastChunk = partial
            _streamingReply.value = partial
            if (streamVoiceTts) {
                val pending = partial.substring(spokenCursor)
                val boundary = findSentenceBoundary(
                    pending,
                    minChars = if (!startedTts) 8 else 30,
                    allowCommaBreak = !startedTts
                )
                if (boundary > 0) {
                    val sentence = pending.substring(0, boundary).trim()
                    spokenCursor += boundary
                    if (sentence.any { it.isLetterOrDigit() }) {
                        voiceEngine.speakQueued(sentence, flush = !startedTts)
                        if (!startedTts) {
                            startedTts = true
                            onVoiceTtsStarted()
                        }
                    }
                }
            }
        }
        if (streamVoiceTts && spokenCursor < lastChunk.length) {
            val tail = lastChunk.substring(spokenCursor).trim()
            if (tail.any { it.isLetterOrDigit() }) {
                voiceEngine.speakQueued(tail, flush = !startedTts)
                if (!startedTts) {
                    startedTts = true
                    onVoiceTtsStarted()
                }
            }
        }
        return lastChunk
    }

    private fun looksLikeLiveInfoQuestion(prompt: String): Boolean {
        val lower = prompt.lowercase(Locale.ROOT)
        val liveKeywords = listOf(
            "আজকের", "এখনকার", "বর্তমান", "লাইভ", "সর্বশেষ", "আবহাওয়া", "আবহাওয়া", "বৃষ্টি", "তাপমাত্রা",
            "খেলা", "স্কোর", "ম্যাচ", "দাম", "বাজারদর", "ডলার", "স্বর্ণ", "রূপা", "পেট্রোল", "খবর",
            "কে এখন", "বর্তমানে কে", "প্রধানমন্ত্রী", "প্রেসিডেন্ট", "সংবাদ",
            "weather", "temperature", "forecast", "live score", "match score", "price of", "exchange rate",
            "dollar rate", "gold price", "latest news", "current ", "today's", "who is the president",
            "who is the prime minister", "right now in", "what happened today"
        )
        return liveKeywords.any { lower.contains(it) }
    }

    private fun isPureQuietOrListenPhrase(text: String): Boolean {
        val clean = text.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return clean in setOf(
            "থামো", "থাম", "চুপ", "চুপ করো", "চুপ কর", "চুপ থাকো", "দাঁড়াও",
            "স্টপ", "স্টপ করো", "স্টপ কর", "আচ্ছা স্টপ করো", "আচ্ছা স্টপ কর", "পজ", "পজ করো", "পজ কর",
            "কথা বলো না", "কথা বন্ধ করো", "শোনো", "একটু থামো",
            "stop", "stop talking", "be quiet", "quiet", "shut up", "pause", "hold on", "wait"
        )
    }

    private fun isMediaStopOrPauseTrigger(text: String): Boolean {
        val clean = text.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return clean in setOf(
            "থামো", "থাম", "একটু থামো", "স্টপ", "স্টপ করো", "স্টপ কর", "আচ্ছা স্টপ করো", "আচ্ছা স্টপ কর",
            "পজ", "পজ করো", "পজ কর", "stop", "pause", "hold on"
        )
    }

    private fun findSentenceBoundary(
        text: String,
        minChars: Int = 48,
        allowCommaBreak: Boolean = false
    ): Int {
        for (i in text.indices) {
            val ch = text[i]
            val isSentenceEnd = ch == '।' || ch == '!' || ch == '?' || ch == '\n' ||
                (ch == '.' && i + 1 < text.length && text[i + 1].isWhitespace())
            val isClauseBreak = allowCommaBreak && (ch == ',' || ch == ';') && i >= 22
            if ((isSentenceEnd && i >= minChars) || isClauseBreak) {
                return i + 1
            }
        }
        return -1
    }

    private fun looksLikeActionOrMemoryPrompt(prompt: String): Boolean {
        val lower = prompt.lowercase(Locale.ROOT)
        val keywords = listOf(
            "open ", "launch ", "close ", "youtube", "instagram", "facebook", "messenger", "settings", "telegram",
            "scroll ", "swipe ", "tap ", "click ", "type ", "go home", "go back", "screenshot", "remind me", "schedule ",
            "volume", "whatsapp", "call ", "dial ", "post ", "status", "create file", "remember ", "my name is", "birthday",
            "routine", "medicine", "copy ", "paste ", "pc ", "analyze screen", "what is on screen", "play ",
            "খোলো", "ওপেন", "চালু কর", "বন্ধ কর", "বের হও", "ইউটিউব", "ইনস্টাগ্রাম", "ইন্সটাগ্রাম", "ফেসবুক", "পোস্ট", "স্ট্যাটাস", "সেটিংস",
            "স্ক্রল", "স্ক্রোল", "ট্যাপ", "ক্লিক", "হোম স্ক্রিন", "স্ক্রিনে কি", "স্ক্রিনে কী",
            "এনালাইসিস", "স্ক্রিনশট", "রিমাইন্ডার", "ভলিউম", "সাউন্ড", "হোয়াটসঅ্যাপ", "মেসেজ",
            "কল কর", "ফোন কর", "ফাইল বানা", "মনে রাখ", "সেভ কর", "জন্মদিন", "রুটিন", "ওষুধ",
            "পিসি", "কম্পিউটার", "কপি কর", "পেস্ট কর", "উপরে যাও", "নিচে যাও", "ব্লুটুথ", "রিমোট"
        )
        return keywords.any { lower.contains(it) }
    }

    private suspend fun handleSinglePassVoiceTurn(
        wavBytes: ByteArray,
        triggeredViaBargeIn: Boolean
    ): Boolean {
        val prefs = preferences.value
        val onlineNow = connectivityObserver.checkCurrentConnectivity() && !prefs.forceOfflineMode
        if (!onlineNow || !prefs.selectedEngine.usesGeminiVoice) return false

        val allMemories = (memoriesState.value as? UiState.Success)?.data.orEmpty()
        val history = (messagesState.value as? UiState.Success)?.data.orEmpty()
        val profile = localJsonStore.personalProfile.value
        val personaDirective = prefs.effectivePersonalityDirective()
        val profileContext = profile.toPromptContext()

        val liveCamBmp = if (_isLiveCameraOn.value) MyraScreenShareService.latestCameraBitmap.value else null
        val liveScreenBmp = if (MyraScreenShareService.isScreenSharing.value) MyraScreenShareService.latestScreenBitmap.value else null
        val (visualBmp, visualLabel) = when {
            liveCamBmp != null -> liveCamBmp to if (_isFrontCamera.value) "Live Front Camera" else "Live Rear Camera"
            liveScreenBmp != null -> liveScreenBmp to "Live Phone Screen Share"
            else -> null to ""
        }
        val liveScreenContext = if (MyraAccessibilityService.isConnected.value) {
            MyraAccessibilityService.buildScreenContextPrompt()
        } else {
            ""
        }

        _isGenerating.value = true
        return try {
            val result = geminiService.processVoiceAudioTurn(
                wavBytes = wavBytes,
                history = history,
                memories = selectRelevantMemories("", allMemories),
                assistantName = prefs.assistantName,
                personalityDirective = personaDirective,
                personalProfileContext = profileContext,
                screenContext = liveScreenContext,
                preferredEngine = prefs.selectedEngine,
                preferredLanguageTag = prefs.voiceLanguageTag,
                bengaliOnlyLock = prefs.bengaliOnlyLock,
                imageBitmap = visualBmp,
                imageSourceLabel = visualLabel
            ) ?: return false

            val prompt = result.transcript.trim()
            if (prompt.isBlank()) {
                return true
            }
            if (voiceEngine.isLikelyEchoPublic(prompt, triggeredViaBargeIn)) {
                return true
            }
            voiceEngine.publishRecognizedTranscript(prompt)

            val lowerPrompt = prompt.lowercase(Locale.ROOT)
            val isHudOrNewsSpecialFlow = isPureQuietOrListenPhrase(prompt) ||
                OfflineAssistantEngine.extractNewsTopicIfRequested(prompt) != null ||
                lowerPrompt.contains("stop camera") ||
                lowerPrompt.contains("ক্যামেরা বন্ধ") ||
                lowerPrompt.contains("লাইভ ক্যামেরা অফ") ||
                lowerPrompt.contains("switch camera") ||
                lowerPrompt.contains("change lens") ||
                lowerPrompt.contains("rear camera") ||
                lowerPrompt.contains("back camera") ||
                lowerPrompt.contains("front camera") ||
                lowerPrompt.contains("ক্যামেরা ঘোরাও") ||
                lowerPrompt.contains("ক্যামেরা সুইচ") ||
                lowerPrompt.contains("সামনের ক্যামেরা") ||
                lowerPrompt.contains("পেছনের ক্যামেরা") ||
                lowerPrompt.contains("open live camera") ||
                lowerPrompt.contains("start live camera") ||
                lowerPrompt.contains("start camera") ||
                lowerPrompt.contains("open camera") ||
                lowerPrompt.contains("turn on camera") ||
                lowerPrompt.contains("enable camera") ||
                lowerPrompt.contains("লাইভ ক্যামেরা") ||
                lowerPrompt.contains("ক্যামেরা ওপেন") ||
                lowerPrompt.contains("ক্যামেরা চালু") ||
                lowerPrompt.contains("ক্যামেরা অন") ||
                lowerPrompt.contains("ক্যামেরা খোল") ||
                lowerPrompt.contains("stop screen share") ||
                lowerPrompt.contains("stop sharing") ||
                lowerPrompt.contains("স্ক্রিন শেয়ার বন্ধ") ||
                lowerPrompt.contains("স্ক্রিন শেয়ার বন্ধ") ||
                Regex("(?i)^(?:add task|new task|today task|টাস্ক যোগ করো|কাজ যোগ করো|আজকের টাস্ক)[:\\s-]+.+")
                    .containsMatchIn(prompt)

            if (isHudOrNewsSpecialFlow) {
                withContext(Dispatchers.Main) {
                    activePromptJob?.cancel()
                    activePromptJob = null
                    _isGenerating.value = false
                    _streamingReply.value = ""
                    sendPrompt(prompt, fromVoice = true)
                }
                return true
            }

            activePromptJob?.cancel()
            activePromptJob = null
            _errorBanner.value = null
            _actionBanner.value = null

            val modelLabel = if (prefs.selectedEngine.isMarkHybrid && prefs.openRouterApiKey.isNotBlank()) {
                "${geminiService.lastActiveGeminiModel} + ${openRouterService.lastOpenRouterModelUsed}"
            } else {
                geminiService.lastActiveGeminiModel
            }
            localJsonStore.addLocalChatMessage(
                userId = currentUserId,
                role = "user",
                content = prompt,
                mode = if (prefs.selectedEngine.isMarkHybrid) "mark-hybrid" else "voice",
                modelUsed = modelLabel
            )
            repository?.let { repo ->
                viewModelScope.launch {
                    repo.addMessage(currentUserId, "user", prompt, "voice", modelLabel)
                }
            }

            val isBnPrompt = prefs.bengaliOnlyLock ||
                prefs.voiceLanguageTag.startsWith("bn", ignoreCase = true) ||
                prompt.any { it in '\u0980'..'\u09FF' }

            var actionNote: String? = null
            var spokenReply: String = result.spokenReply.trim()
            var streamedTtsStarted = false
            val canStreamTtsNow = prefs.autoSpeakReplies && prefs.elevenLabsApiKey.isBlank()

            // Prefer deterministic instant device engine first when intent is "none" or device/YouTube control
            val quickAction = if (result.intentType == "none" || result.intentType in setOf(
                    "youtube_play", "open_app", "close_app", "go_home", "go_back",
                    "scroll_down", "scroll_up", "set_volume", "bt_remote_action",
                    "bluetooth_connect", "bluetooth_disconnect", "bluetooth_scan"
                )
            ) {
                offlineEngine.tryQuickDeviceCommand(
                    prompt = prompt,
                    assistantName = prefs.assistantName,
                    isBengali = isBnPrompt,
                    profile = profile
                )
            } else null

            if (quickAction != null) {
                actionNote = quickAction.executedActionNote
                if (actionNote != null) {
                    _actionBanner.value = actionNote
                }
                spokenReply = quickAction.replyText.ifBlank { spokenReply }
                persistMemoryAndProfileFromTurn(
                    memoryTitle = result.memoryTitle,
                    memoryContent = result.memoryContent,
                    memoryCategory = result.memoryCategory,
                    profileField = result.profileField,
                    profileValue = result.profileValue
                )
            } else if (result.intentType == "live_web_answer" ||
                (result.intentType == "none" && looksLikeLiveInfoQuestion(prompt)) ||
                (result.intentType == "none" && prefs.selectedEngine.isMarkHybrid && prefs.openRouterApiKey.isNotBlank() && visualBmp == null && prompt.length > 26)
            ) {
                persistMemoryAndProfileFromTurn(
                    memoryTitle = result.memoryTitle,
                    memoryContent = result.memoryContent,
                    memoryCategory = result.memoryCategory,
                    profileField = result.profileField,
                    profileValue = result.profileValue
                )
                val needsWebGround = result.intentType == "live_web_answer" || looksLikeLiveInfoQuestion(prompt)
                val webGround = if (needsWebGround) {
                    openRouterService.fetchLiveGroundContext(result.target.ifBlank { prompt })
                } else {
                    ""
                }
                if (webGround.isNotBlank()) {
                    _actionBanner.value = "Mark-XXXIX Live Web Grounded"
                }
                val nowFormatted = SimpleDateFormat("dd MMMM yyyy, EEEE, hh:mm a", Locale.US).format(Date())
                val sysVoicePrompt = buildString {
                    append("You are ${prefs.assistantName}, a warm, fast Android AI voice companion. Current Time: $nowFormatted. ")
                    append("Personality: $personaDirective Response style: ${prefs.responseStyle}. ")
                    if (isBnPrompt) {
                        append("LANGUAGE LOCK = BANGLADESHI BENGALI (বাংলা): Answer STRICTLY in warm, clear, everyday Bangladeshi Bengali (বাংলা বর্ণমালা) in 1-3 crisp spoken sentences, plain text only, zero markdown or English sentences. ")
                    } else {
                        append("Keep spoken reply natural, warm, 1-3 crisp sentences, plain text only. ")
                    }
                    if (profileContext.isNotBlank()) append("\nProfile:\n$profileContext")
                    if (webGround.isNotBlank()) append("\nLive Web Facts:\n$webGround")
                }
                val groundedPrompt = if (webGround.isNotBlank()) "$prompt\n[Live Web Facts:\n$webGround]" else prompt
                val activeLangTag = if (isBnPrompt) "bn-BD" else prefs.voiceLanguageTag
                val relevantMemories = selectRelevantMemories(prompt, allMemories)

                val streamedAnswer = if (prefs.selectedEngine.isMarkHybrid && prefs.openRouterApiKey.isNotBlank()) {
                    try {
                        streamOpenRouterWithVoiceTts(
                            apiKey = prefs.openRouterApiKey,
                            model = prefs.openRouterModel,
                            systemPrompt = sysVoicePrompt,
                            userMessage = groundedPrompt,
                            history = history,
                            maxTokens = 320,
                            streamVoiceTts = canStreamTtsNow,
                            onVoiceTtsStarted = { streamedTtsStarted = true }
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        streamGeminiTextWithVoiceTts(
                            prompt = groundedPrompt,
                            history = history,
                            memories = relevantMemories,
                            deepResearch = false,
                            usePro = false,
                            prefs = prefs,
                            personaDirective = personaDirective,
                            profileContext = profileContext,
                            isVoiceSession = true,
                            liveScreenContext = liveScreenContext,
                            activeLangTag = activeLangTag,
                            streamVoiceTts = canStreamTtsNow && !streamedTtsStarted,
                            onVoiceTtsStarted = { streamedTtsStarted = true }
                        )
                    }
                } else {
                    streamGeminiTextWithVoiceTts(
                        prompt = groundedPrompt,
                        history = history,
                        memories = relevantMemories,
                        deepResearch = false,
                        usePro = false,
                        prefs = prefs,
                        personaDirective = personaDirective,
                        profileContext = profileContext,
                        isVoiceSession = true,
                        liveScreenContext = liveScreenContext,
                        activeLangTag = activeLangTag,
                        streamVoiceTts = canStreamTtsNow,
                        onVoiceTtsStarted = { streamedTtsStarted = true }
                    )
                }
                if (streamedAnswer.isNotBlank()) {
                    spokenReply = streamedAnswer.trim()
                }
            } else if (result.intentType != "none") {
                val outcome = executeDetectedAction(
                    prompt = prompt,
                    intentType = result.intentType,
                    target = result.target,
                    value = result.value,
                    assistantReply = spokenReply,
                    memoryTitle = result.memoryTitle,
                    memoryContent = result.memoryContent,
                    memoryCategory = result.memoryCategory,
                    profileField = result.profileField,
                    profileValue = result.profileValue
                )
                if (outcome != null) {
                    actionNote = outcome.first
                    if (!outcome.second.isNullOrBlank()) {
                        spokenReply = outcome.second!!
                    }
                }
            } else {
                persistMemoryAndProfileFromTurn(
                    memoryTitle = result.memoryTitle,
                    memoryContent = result.memoryContent,
                    memoryCategory = result.memoryCategory,
                    profileField = result.profileField,
                    profileValue = result.profileValue
                )
            }

            if (spokenReply.isBlank()) {
                spokenReply = if (isBnPrompt) {
                    "জি বলুন, আমি আপনার কথা শুনেছি।"
                } else {
                    "Got it, I'm right here."
                }
            }

            val combinedReply = if (!actionNote.isNullOrBlank()) {
                "⚡ $actionNote\n\n$spokenReply"
            } else {
                spokenReply
            }
            val finalSpokenText = spokenReply

            withContext(Dispatchers.Main) {
                _isGenerating.value = false
                saveAssistantReply(
                    combinedReply = combinedReply,
                    modeLabel = if (visualBmp != null) "live-vision" else "voice",
                    modelLabel = modelLabel,
                    fromVoice = true,
                    autoSpeak = prefs.autoSpeakReplies && !streamedTtsStarted,
                    spokenText = finalSpokenText,
                    preferFastLocal = false
                )
            }

            if (result.memoryTitle.isNullOrBlank() && result.profileField.isNullOrBlank()) {
                captureConversationMemoryInBackground(
                    userPrompt = prompt,
                    assistantReply = finalSpokenText,
                    existingMemories = allMemories,
                    onlineNow = true,
                    prefs = prefs
                )
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Single-pass voice turn error: ${e.message}")
            false
        } finally {
            _isGenerating.value = false
        }
    }

    private suspend fun persistMemoryAndProfileFromTurn(
        memoryTitle: String?,
        memoryContent: String?,
        memoryCategory: String?,
        profileField: String?,
        profileValue: String?
    ) {
        if (!profileField.isNullOrBlank() && profileField != "none" && !profileValue.isNullOrBlank()) {
            val updated = localJsonStore.updateProfileField(profileField, profileValue)
            if (updated) {
                repository?.savePersonalProfileVault(currentUserId, localJsonStore.personalProfile.value)
                _actionBanner.value = "Updated local JSON & cloud profile ($profileField)"
            }
        }
        if (!memoryTitle.isNullOrBlank() && !memoryContent.isNullOrBlank()) {
            val cat = memoryCategory ?: "fact"
            localJsonStore.addLocalMemory(
                userId = currentUserId,
                title = memoryTitle,
                content = memoryContent,
                category = cat,
                pinned = true
            )
            repository?.addMemory(
                userId = currentUserId,
                title = memoryTitle,
                content = memoryContent,
                category = cat,
                pinned = true
            )
        }
    }

    private suspend fun tryDetectAndRunCommand(
        prompt: String,
        memories: List<AiMemory>,
        personalProfileContext: String = "",
        screenContext: String = "",
        preferredEngine: AiEngine = AiEngine.GEMINI_AUTO
    ): Pair<String, String?>? {
        val prefs = preferences.value
        return try {
            val action = withTimeoutOrNull(2_400L) {
                if (preferredEngine == AiEngine.OPEN_ROUTER && prefs.openRouterApiKey.isNotBlank()) {
                    openRouterService.detectActionAndMemoryWithOpenRouter(
                        apiKey = prefs.openRouterApiKey,
                        preferredModel = prefs.openRouterModel,
                        userText = prompt,
                        memories = memories,
                        personalProfileContext = personalProfileContext,
                        screenContext = screenContext
                    )
                } else {
                    geminiService.detectActionAndMemory(
                        prompt,
                        memories,
                        personalProfileContext,
                        screenContext,
                        preferredEngine
                    ) ?: if (preferredEngine.isMarkHybrid && prefs.openRouterApiKey.isNotBlank()) {
                        openRouterService.detectActionAndMemoryWithOpenRouter(
                            apiKey = prefs.openRouterApiKey,
                            preferredModel = prefs.openRouterModel,
                            userText = prompt,
                            memories = memories,
                            personalProfileContext = personalProfileContext,
                            screenContext = screenContext
                        )
                    } else {
                        null
                    }
                }
            } ?: return null
            executeDetectedAction(
                prompt = prompt,
                intentType = action.intentType,
                target = action.target,
                value = action.value,
                assistantReply = action.assistantReply,
                memoryTitle = action.memoryToSaveTitle,
                memoryContent = action.memoryToSaveContent,
                memoryCategory = action.memoryCategory,
                profileField = action.profileUpdateField,
                profileValue = action.profileUpdateValue
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Command NLU skipped: ${e.message}")
            null
        }
    }

    private suspend fun executeDetectedAction(
        prompt: String,
        intentType: String,
        target: String,
        value: String,
        assistantReply: String = "",
        memoryTitle: String? = null,
        memoryContent: String? = null,
        memoryCategory: String? = null,
        profileField: String? = null,
        profileValue: String? = null
    ): Pair<String, String?>? {
        persistMemoryAndProfileFromTurn(
            memoryTitle = memoryTitle,
            memoryContent = memoryContent,
            memoryCategory = memoryCategory,
            profileField = profileField,
            profileValue = profileValue
        )
        var overrideSpokenReply: String? = null
        val note: String? = when (intentType) {
            "open_app" -> {
                val launched = systemControl.launchAppByNameOrPackage(target)
                if (launched) "Launched $target" else "Could not find installed app '$target'"
            }
            "close_app" -> {
                systemControl.closeOrMinimizeApp(target)
            }
            "youtube_play" -> {
                val steps = value.filter { it.isDigit() }.toIntOrNull() ?: 0
                systemControl.automateYouTubeSearchScrollAndPlay(
                    query = target.ifBlank { prompt },
                    scrollDownSteps = steps,
                    autoPlay = true
                )
            }
            "scroll_down" -> {
                val ok = MyraAccessibilityService.swipeDirection("up")
                if (ok) "Scrolled down" else "Enable Accessibility Service to scroll other apps"
            }
            "scroll_up" -> {
                val ok = MyraAccessibilityService.swipeDirection("down")
                if (ok) "Scrolled up" else "Enable Accessibility Service to scroll other apps"
            }
            "click_ui" -> {
                val ok = MyraAccessibilityService.clickElementFuzzy(target)
                if (ok) "Tapped '$target'" else "Could not find '$target' on screen (ensure Accessibility Service is on)"
            }
            "analyze_screen" -> {
                MyraAccessibilityService.refreshSnapshot()
                val snap = MyraAccessibilityService.latestSnapshot.value
                if (snap != null) "Read screen: ${snap.appLabel}" else "Enable MYRA Screen Reader in Permissions to inspect active screen"
            }
            "type_text" -> {
                val textToType = value.ifBlank { target }
                val ok = MyraAccessibilityService.performTextInput(textToType)
                if (ok) "Typed '$textToType'" else "No focused input box found (ensure Accessibility Service is on)"
            }
            "go_home" -> {
                val ok = MyraAccessibilityService.runGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                if (ok) "Navigated Home" else "Enable Accessibility Service for global Home navigation"
            }
            "go_back" -> {
                val ok = MyraAccessibilityService.runGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                if (ok) "Navigated Back" else "Enable Accessibility Service for global Back navigation"
            }
            "take_screenshot" -> {
                val ok = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    MyraAccessibilityService.runGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
                } else false
                if (ok) "Captured screenshot" else "Enable Accessibility Service to capture screenshots"
            }
            "schedule_task" -> {
                val time = value.ifBlank { "08:00" }
                val title = target.ifBlank { "MYRA Reminder" }
                val wf = AutomationWorkflow(
                    id = "wf_${System.currentTimeMillis()}",
                    userId = currentUserId,
                    name = title,
                    triggerType = "scheduled",
                    scheduleTime = time,
                    actionType = "ai_briefing",
                    actionParam = title,
                    enabled = true
                )
                localJsonStore.addLocalWorkflow(wf)
                TaskScheduler.scheduleWorkflow(appContext, wf)
                repository?.addWorkflow(currentUserId, title, "scheduled", "", time, "ai_briefing", title)
                "Scheduled '$title' daily at $time"
            }
            "set_volume" -> {
                val pct = value.filter { it.isDigit() }.toIntOrNull()
                if (pct != null) {
                    systemControl.setMediaVolumePercent(pct)
                    "Media volume set to ${pct.coerceIn(0, 100)}%"
                } else null
            }
            "web_search" -> {
                if (target.isNotBlank()) {
                    systemControl.searchWeb(target)
                    "Opened web search for '$target'"
                } else null
            }
            "whatsapp_call" -> {
                systemControl.automateWhatsApp(
                    contactQuery = target,
                    makeVoiceCall = true
                )
            }
            "whatsapp_video_call" -> {
                systemControl.automateWhatsApp(
                    contactQuery = target,
                    makeVideoCall = true
                )
            }
            "whatsapp_draft" -> {
                systemControl.automateWhatsApp(
                    contactQuery = target,
                    messageBody = value
                )
            }
            "facebook_post" -> {
                val res = systemControl.automateFacebookPost(value.ifBlank { target })
                overrideSpokenReply = res
                res
            }
            "place_call" -> {
                systemControl.placePhoneCall(target)
            }
            "create_file" -> {
                val fileName = target.ifBlank { "myra_note_${System.currentTimeMillis()}.txt" }
                val ok = systemControl.createWorkspaceFile("", fileName, value)
                if (ok) "Created workspace file '$fileName'" else null
            }
            "save_memory" -> {
                val title = target.ifBlank { "Saved Note" }
                val content = value.ifBlank { prompt }
                localJsonStore.addLocalMemory(currentUserId, title, content, "fact", true)
                repository?.addMemory(currentUserId, title, content, "fact", true)
                "Saved to AI Memory & JSON: $title"
            }
            "pc_copy" -> pcHidController.sendShortcut("copy")
            "pc_paste" -> pcHidController.sendShortcut("paste")
            "pc_shortcut" -> {
                val keyOrCombo = target.ifBlank { value }.lowercase()
                when (keyOrCombo) {
                    "enter", "esc", "backspace", "tab", "space", "win", "up", "down", "left", "right" ->
                        pcHidController.sendSpecialKey(keyOrCombo.uppercase())
                    else -> pcHidController.sendShortcut(keyOrCombo)
                }
            }
            "pc_type" -> {
                val textToType = value.ifBlank { target }
                val enterAfter = target.equals("enter", ignoreCase = true)
                pcHidController.typeText(textToType, pressEnterAfter = enterAfter)
            }
            "pc_open_app" -> {
                val cmd = target.ifBlank { value }
                pcHidController.runPcLaunchWorkflow(cmd)
            }
            "pc_click" -> {
                when (target.lowercase()) {
                    "right" -> if (pcHidController.clickMouse(PcHidController.MOUSE_RIGHT)) "Sent Right Click to PC" else "Connect your PC via Bluetooth HID first."
                    "double" -> if (pcHidController.doubleClickLeft()) "Sent Double Click to PC" else "Connect your PC via Bluetooth HID first."
                    "scroll_up" -> if (pcHidController.scrollWheel(3)) "Scrolled Up on PC" else "Connect your PC via Bluetooth HID first."
                    "scroll_down" -> if (pcHidController.scrollWheel(-3)) "Scrolled Down on PC" else "Connect your PC via Bluetooth HID first."
                    else -> if (pcHidController.clickMouse(PcHidController.MOUSE_LEFT)) "Sent Left Click to PC" else "Connect your PC via Bluetooth HID first."
                }
            }
            "bluetooth_connect" -> {
                val isBn = prompt.any { it in '\u0980'..'\u09FF' }
                val res = bluetoothPeer.connectBluetoothByVoice(
                    rawQuery = target.ifBlank { prompt },
                    pcHid = pcHidController,
                    preferPeerLink = value.equals("peer", ignoreCase = true),
                    isBengali = isBn
                )
                overrideSpokenReply = res.replyText
                res.actionNote ?: res.replyText
            }
            "bluetooth_disconnect" -> {
                val isBn = prompt.any { it in '\u0980'..'\u09FF' }
                val res = bluetoothPeer.disconnectAllBluetoothByVoice(pcHidController, isBn)
                overrideSpokenReply = res.replyText
                res.actionNote ?: res.replyText
            }
            "bluetooth_scan" -> {
                val isBn = prompt.any { it in '\u0980'..'\u09FF' }
                val res = bluetoothPeer.scanBluetoothByVoice(isBn)
                overrideSpokenReply = res.replyText
                res.actionNote ?: res.replyText
            }
            "bt_remote_action" -> {
                val act = target.ifBlank { value }.lowercase()
                when (act) {
                    "up", "down", "left", "right", "ok", "enter" -> pcHidController.sendRemoteDpad(act)
                    else -> pcHidController.sendConsumerCommand(act)
                }
            }
            else -> null
        }
        return note?.let {
            _actionBanner.value = it
            val spokenConfirm = overrideSpokenReply ?: assistantReply.takeIf { r -> r.isNotBlank() }
            it to spokenConfirm
        }
    }

    fun clearChatHistory() {
        val currentMessages = (messagesState.value as? UiState.Success)?.data.orEmpty()
        viewModelScope.launch {
            localJsonStore.clearLocalChats()
            if (repository != null && currentMessages.isNotEmpty()) {
                repository.clearConversation(currentUserId, currentMessages.map { it.id })
                    .onFailure { _errorBanner.value = it.localizedMessage ?: "Failed to clear cloud chat." }
            }
        }
    }

    fun addMemory(title: String, content: String, category: String) {
        viewModelScope.launch {
            localJsonStore.addLocalMemory(currentUserId, title, content, category, pinned = true)
            if (repository != null) {
                repository.addMemory(currentUserId, title, content, category, pinned = true)
                    .onSuccess { _actionBanner.value = "Memory saved to JSON & cloud vault." }
                    .onFailure { _actionBanner.value = "Memory saved locally to JSON (offline)." }
            } else {
                _actionBanner.value = "Memory saved locally to JSON."
            }
        }
    }

    fun loadBuiltInSampleMemories() {
        viewModelScope.launch {
            localJsonStore.awaitLoaded()
            val added = localJsonStore.seedBuiltInSampleMemories(currentUserId)
            settingsStore.markSampleMemoriesSeededV1()
            if (added.isNotEmpty() && repository != null) {
                added.forEach { mem ->
                    repository.addMemory(currentUserId, mem.title, mem.content, mem.category, mem.pinned)
                }
            }
            _actionBanner.value = if (added.isNotEmpty()) {
                "Added ${added.size} built-in sample memories."
            } else {
                "Built-in sample memories are already loaded."
            }
        }
    }

    private fun selectRelevantMemories(prompt: String, memories: List<AiMemory>): List<AiMemory> {
        if (memories.size <= 24) {
            return memories.sortedByDescending { it.pinned }
        }
        val queryTokens = prompt.lowercase(Locale.ROOT)
            .split(Regex("\\s+"))
            .filter { it.length >= 2 }
            .toSet()
        return memories.sortedByDescending { mem ->
            val lowerTitle = mem.title.lowercase(Locale.ROOT)
            val lowerContent = mem.content.lowercase(Locale.ROOT)
            val matchScore = queryTokens.count { tok ->
                lowerTitle.contains(tok) || lowerContent.contains(tok)
            }
            (if (mem.pinned) 100 else 0) + matchScore * 20
        }.take(28)
    }

    private fun captureConversationMemoryInBackground(
        userPrompt: String,
        assistantReply: String,
        existingMemories: List<AiMemory>,
        onlineNow: Boolean,
        prefs: MyraPreferences
    ) {
        val clean = userPrompt.trim()
        if (clean.length < 6 || isPureQuietOrListenPhrase(clean)) return
        val lower = clean.lowercase(Locale.ROOT)
        if (lower in setOf("hi", "hello", "hey", "ok", "okay", "হ্যালো", "হাই", "আচ্ছা", "ঠিক আছে", "ধন্যবাদ", "thanks")) {
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                // 1. Fast deterministic Bengali/English conversation capture
                val quickSaved = tryDeterministicMemoryCapture(clean, lower)
                if (quickSaved) return@launch

                // 2. Non-blocking Gemini conversation memory extraction for richer facts/plans/preferences
                if (onlineNow && clean.length >= 16 && assistantReply.isNotBlank()) {
                    val extracted = geminiService.extractMemoryFromConversationTurn(
                        userText = clean,
                        assistantReply = assistantReply.take(400),
                        existingMemories = existingMemories,
                        preferredEngine = prefs.selectedEngine
                    ) ?: return@launch

                    if (!extracted.profileUpdateField.isNullOrBlank() && !extracted.profileUpdateValue.isNullOrBlank()) {
                        if (localJsonStore.updateProfileField(extracted.profileUpdateField, extracted.profileUpdateValue)) {
                            repository?.savePersonalProfileVault(currentUserId, localJsonStore.personalProfile.value)
                        }
                    }
                    val memTitle = extracted.memoryToSaveTitle
                    val memContent = extracted.memoryToSaveContent
                    if (!memTitle.isNullOrBlank() && !memContent.isNullOrBlank()) {
                        val cat = extracted.memoryCategory ?: "fact"
                        localJsonStore.addLocalMemory(
                            userId = currentUserId,
                            title = memTitle,
                            content = memContent,
                            category = cat,
                            pinned = true
                        )
                        repository?.addMemory(
                            userId = currentUserId,
                            title = memTitle,
                            content = memContent,
                            category = cat,
                            pinned = true
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun tryDeterministicMemoryCapture(cleanPrompt: String, lower: String): Boolean {
        val explicitRememberCues = listOf(
            "মনে রাখ", "মনে রেখ", "ভুলে যেও না", "সেভ কর", "সেভ রাখ", "লিখে রাখ",
            "remember ", "don't forget", "save this", "note that"
        )
        if (explicitRememberCues.any { lower.contains(it) }) {
            val fact = cleanPrompt
                .replace(Regex("(?i)^(remember|don't forget|save this|note that)\\s*(that\\s*)?"), "")
                .replace(Regex("(মনে রাখবে|মনে রাখো|মনে রাখ|মনে রেখো|ভুলে যেও না|সেভ করো|সেভ রাখো|লিখে রাখো)\\s*(যে\\s*)?"), "")
                .trim()
            if (fact.length >= 3) {
                saveCapturedMemory("কথোপকথন নোট", fact, "fact")
                return true
            }
        }

        val nameMatch = Regex("(?i)(?:আমার নাম|আমাকে\\s+ডাকবে|my name is|call me)\\s+([^।,!?\n]{2,32})").find(cleanPrompt)
        if (nameMatch != null) {
            val capturedName = nameMatch.groupValues[1]
                .replace(Regex("(বলে|নামে|ডাকবে)"), "")
                .trim()
            if (capturedName.isNotBlank()) {
                val field = if (lower.contains("call me") || lower.contains("ডাকবে")) "nickname" else "fullName"
                if (localJsonStore.updateProfileField(field, capturedName)) {
                    repository?.savePersonalProfileVault(currentUserId, localJsonStore.personalProfile.value)
                }
                saveCapturedMemory("আমার নাম", "ব্যবহারকারীর নাম: $capturedName", "fact")
                return true
            }
        }

        val personalFactCues = listOf(
            "আমি থাকি", "আমার বাসা", "আমার বাড়ি", "আমার বাড়ি", "আমার জন্মদিন", "আমার প্রিয়", "আমার প্রিয়",
            "আমি পছন্দ করি", "আমি ভালোবাসি", "আমি অপছন্দ করি", "আমি প্রতিদিন", "আমার কাজ", "আমার অফিস",
            "আগামীকাল আমার", "কালকে আমার", "আজকে আমার", "আমার মা", "আমার বাবা", "আমার ভাই", "আমার বোন",
            "i live in", "my birthday is", "my favorite", "i love ", "i dislike ", "every day i ", "tomorrow i have"
        )
        if (personalFactCues.any { lower.contains(it) } && cleanPrompt.length >= 10) {
            val category = when {
                lower.contains("পছন্দ") || lower.contains("ভালোবাসি") || lower.contains("প্রিয়") ||
                    lower.contains("প্রিয়") || lower.contains("favorite") || lower.contains("love") -> "preference"
                lower.contains("প্রতিদিন") || lower.contains("every day") || lower.contains("সকালে") || lower.contains("রাতে") -> "routine"
                lower.contains("মা") || lower.contains("বাবা") || lower.contains("ভাই") || lower.contains("বোন") -> "contact"
                else -> "fact"
            }
            val title = when (category) {
                "preference" -> "পছন্দ ও আগ্রহ"
                "routine" -> "দৈনন্দিন অভ্যাস"
                "contact" -> "পরিবার ও পরিচিতি"
                else -> "ব্যক্তিগত তথ্য"
            }
            saveCapturedMemory(title, cleanPrompt, category)
            return true
        }
        return false
    }

    private suspend fun saveCapturedMemory(title: String, content: String, category: String) {
        localJsonStore.addLocalMemory(
            userId = currentUserId,
            title = title,
            content = content,
            category = category,
            pinned = true
        )
        repository?.addMemory(
            userId = currentUserId,
            title = title,
            content = content,
            category = category,
            pinned = true
        )
    }

    fun toggleMemoryPinned(memory: AiMemory) {
        viewModelScope.launch {
            localJsonStore.toggleLocalMemoryPinned(memory.id, !memory.pinned)
            repository?.toggleMemoryPinned(currentUserId, memory.id, !memory.pinned)
        }
    }

    fun deleteMemory(memoryId: String) {
        viewModelScope.launch {
            localJsonStore.deleteLocalMemory(memoryId)
            repository?.deleteMemory(currentUserId, memoryId)
        }
    }

    fun setAssistantName(name: String) {
        lastLocalSettingsEditAtMs = System.currentTimeMillis()
        viewModelScope.launch {
            settingsStore.setAssistantName(name)
            syncSettingsSnapshotToCloud()
        }
    }

    fun setPersonality(id: String, customPrompt: String? = null) {
        lastLocalSettingsEditAtMs = System.currentTimeMillis()
        viewModelScope.launch {
            settingsStore.setPersonality(id, customPrompt)
            syncSettingsSnapshotToCloud()
        }
    }

    fun setResponseStyle(style: String) {
        lastLocalSettingsEditAtMs = System.currentTimeMillis()
        viewModelScope.launch {
            settingsStore.setResponseStyle(style)
            syncSettingsSnapshotToCloud()
        }
    }

    fun setVoicePreset(preset: String) {
        val enforcedId = com.example.core.enforceFemalePreset(preset, preferences.value.femaleVoiceLock)
        val resolved = com.example.core.resolveVoicePreset(enforcedId)
        lastLocalSettingsEditAtMs = System.currentTimeMillis()
        voiceEngine.updateVoicePresetImmediate(resolved.id)
        settingsSyncJob?.cancel()
        settingsSyncJob = viewModelScope.launch {
            settingsStore.setVoicePreset(resolved.id)
            syncSettingsSnapshotToCloud()
        }
    }

    fun setVoiceVolumePercent(volume: Int) {
        lastLocalSettingsEditAtMs = System.currentTimeMillis()
        viewModelScope.launch {
            settingsStore.setVoiceVolumePercent(volume)
            systemControl.setMediaVolumePercent(volume)
            syncSettingsSnapshotToCloud()
        }
    }

    fun selectEngine(engine: AiEngine) {
        lastLocalSettingsEditAtMs = System.currentTimeMillis()
        viewModelScope.launch {
            settingsStore.setEngine(engine)
            syncSettingsSnapshotToCloud()
            _actionBanner.value = "Active AI Brain: ${engine.displayName}"
        }
    }

    fun cycleActiveEngine() {
        val prefs = preferences.value
        val available = buildList {
            add(AiEngine.GEMINI_AUTO)
            add(AiEngine.MARK_HYBRID)
            if (prefs.openRouterApiKey.isNotBlank()) add(AiEngine.OPEN_ROUTER)
            if (prefs.groqApiKeys.isNotBlank()) add(AiEngine.GROQ)
        }
        val currentIdx = available.indexOf(prefs.selectedEngine)
        val next = available[(currentIdx + 1) % available.size]
        selectEngine(next)
    }

    fun saveOpenRouterConfig(
        apiKey: String,
        model: String,
        selectEngineAfterSave: AiEngine? = AiEngine.MARK_HYBRID,
        verifyConnection: Boolean = true
    ) {
        lastLocalSettingsEditAtMs = System.currentTimeMillis()
        viewModelScope.launch {
            _errorBanner.value = null
            val cleanedKey = OpenRouterAndWebService.parseApiKeys(apiKey).firstOrNull() ?: apiKey.trim()
            val cleanedModel = model.trim().ifBlank { "google/gemini-2.0-flash-exp:free" }
            settingsStore.setOpenRouterConfig(cleanedKey, cleanedModel)
            if (cleanedKey.isNotBlank() && selectEngineAfterSave != null) {
                settingsStore.setEngine(selectEngineAfterSave)
            }
            syncSettingsSnapshotToCloud()

            if (cleanedKey.isBlank()) {
                _actionBanner.value = "OpenRouter key cleared."
                return@launch
            }
            if (!verifyConnection) {
                _actionBanner.value = if (repository != null) {
                    "OpenRouter settings saved & synced to Google account."
                } else {
                    "OpenRouter settings saved locally."
                }
                return@launch
            }
            _isTestingOpenRouterKey.value = true
            _actionBanner.value = "OpenRouter saved. Testing Mark-XXXIX-OR connection..."
            val res = openRouterService.testOpenRouterConnection(cleanedKey, cleanedModel)
            _isTestingOpenRouterKey.value = false
            res.onSuccess { activeModel ->
                _errorBanner.value = null
                _actionBanner.value = "Mark-XXXIX-OR OpenRouter active ($activeModel)!"
            }.onFailure { err ->
                _actionBanner.value = null
                _errorBanner.value = "OpenRouter test failed: ${err.message?.take(200) ?: "Connection error"}"
            }
        }
    }

    fun saveGroqKeys(keys: String, selectAsEngine: Boolean = true, verifyConnection: Boolean = true) {
        lastLocalSettingsEditAtMs = System.currentTimeMillis()
        viewModelScope.launch {
            _errorBanner.value = null
            val cleaned = OpenRouterAndWebService.parseApiKeys(keys).joinToString(",")
            settingsStore.setGroqKeys(cleaned)
            if (selectAsEngine && cleaned.isNotBlank()) {
                settingsStore.setEngine(AiEngine.GROQ)
            }
            syncSettingsSnapshotToCloud()

            if (cleaned.isBlank()) {
                _actionBanner.value = "Groq keys cleared."
                return@launch
            }

            if (!verifyConnection) {
                _actionBanner.value = if (repository != null) {
                    "Groq keys saved & synced to Google account."
                } else {
                    "Groq keys saved locally."
                }
                return@launch
            }

            _isTestingGroqKey.value = true
            _actionBanner.value = "Groq key saved. Testing connection..."
            val result = openRouterService.testGroqConnection(cleaned)
            _isTestingGroqKey.value = false
            result.onSuccess { modelUsed ->
                _errorBanner.value = null
                _actionBanner.value = "Groq API connected & active ($modelUsed)!"
            }.onFailure { err ->
                _actionBanner.value = null
                _errorBanner.value = "Groq key error: ${err.message?.take(200) ?: "Connection failed"}"
            }
        }
    }

    fun saveGeminiApiKey(key: String, selectAsEngine: Boolean = false) {
        lastLocalSettingsEditAtMs = System.currentTimeMillis()
        viewModelScope.launch {
            _errorBanner.value = null
            val trimmed = key.trim()
            settingsStore.setGeminiApiKey(trimmed)
            if (selectAsEngine) {
                val cur = settingsStore.preferences.first().selectedEngine
                if (!cur.isGemini) {
                    settingsStore.setEngine(AiEngine.GEMINI_AUTO)
                }
            }
            syncSettingsSnapshotToCloud()
            _actionBanner.value = when {
                trimmed.isBlank() && repository != null -> "Custom Gemini key cleared & synced — using Firebase AI Logic."
                trimmed.isBlank() -> "Custom Gemini key cleared — using Firebase AI Logic."
                repository != null -> "Gemini API key saved & synced to your Google account."
                else -> "Gemini API key saved locally on this device."
            }
        }
    }

    fun saveElevenLabsKey(key: String) {
        lastLocalSettingsEditAtMs = System.currentTimeMillis()
        viewModelScope.launch {
            settingsStore.setElevenLabsKey(key)
            syncSettingsSnapshotToCloud()
            _actionBanner.value = if (repository != null) {
                "ElevenLabs key saved & synced to Google account."
            } else {
                "ElevenLabs key saved locally."
            }
        }
    }

    fun setVoiceLanguage(tag: String) {
        lastLocalSettingsEditAtMs = System.currentTimeMillis()
        viewModelScope.launch {
            val effectiveTag = if (preferences.value.bengaliOnlyLock && !tag.startsWith("bn", ignoreCase = true)) {
                "bn-BD"
            } else {
                tag
            }
            settingsStore.setVoiceLanguage(effectiveTag)
            settingsStore.markBnDefaultMigratedV3()
            syncSettingsSnapshotToCloud()
        }
    }

    fun setBengaliOnlyLock(locked: Boolean) {
        lastLocalSettingsEditAtMs = System.currentTimeMillis()
        viewModelScope.launch {
            settingsStore.setBengaliOnlyLock(locked)
            if (locked) {
                settingsStore.setVoiceLanguage("bn-BD")
            }
            syncSettingsSnapshotToCloud()
        }
    }

    fun setFemaleVoiceLock(locked: Boolean) {
        lastLocalSettingsEditAtMs = System.currentTimeMillis()
        viewModelScope.launch {
            settingsStore.setFemaleVoiceLock(locked)
            if (locked) {
                val safeFemale = com.example.core.enforceFemalePreset(preferences.value.voicePreset, true)
                voiceEngine.updateVoicePresetImmediate(safeFemale)
            }
            syncSettingsSnapshotToCloud()
        }
    }

    fun setAutoSpeak(enabled: Boolean) {
        lastLocalSettingsEditAtMs = System.currentTimeMillis()
        viewModelScope.launch {
            settingsStore.setAutoSpeak(enabled)
            syncSettingsSnapshotToCloud()
        }
    }

    fun setWakeWord(enabled: Boolean) {
        lastLocalSettingsEditAtMs = System.currentTimeMillis()
        viewModelScope.launch {
            settingsStore.setWakeWord(enabled)
            syncSettingsSnapshotToCloud()
        }
    }

    fun setSpeechRate(rate: Float) {
        lastLocalSettingsEditAtMs = System.currentTimeMillis()
        viewModelScope.launch {
            settingsStore.setSpeechRate(rate)
            syncSettingsSnapshotToCloud()
        }
    }

    fun setDarkTheme(dark: Boolean) {
        lastLocalSettingsEditAtMs = System.currentTimeMillis()
        viewModelScope.launch {
            settingsStore.setDarkTheme(dark)
            syncSettingsSnapshotToCloud()
        }
    }

    fun setForceOfflineMode(offline: Boolean) {
        lastLocalSettingsEditAtMs = System.currentTimeMillis()
        viewModelScope.launch { settingsStore.setForceOfflineMode(offline) }
    }

    fun saveGitHubConfig(repo: String, token: String, checkNow: Boolean = true) {
        val cleanRepo = repo.trim()
        val cleanToken = token.trim()
        viewModelScope.launch {
            _gitHubUpdateError.value = null
            settingsStore.setGitHubConfig(cleanRepo, cleanToken)
            if (cleanRepo.isBlank()) {
                _gitHubUpdateStatus.value = null
                _actionBanner.value = "GitHub repository cleared."
                return@launch
            }
            if (checkNow) {
                checkGitHubAppUpdate(repoOverride = cleanRepo, tokenOverride = cleanToken)
            } else {
                _actionBanner.value = "GitHub repository saved."
            }
        }
    }

    fun checkGitHubAppUpdate(repoOverride: String? = null, tokenOverride: String? = null) {
        if (_isCheckingAppUpdate.value) return
        val prefs = preferences.value
        val targetRepo = (repoOverride ?: prefs.githubRepo).trim()
        val targetToken = (tokenOverride ?: prefs.githubToken).trim()
        viewModelScope.launch {
            _gitHubUpdateError.value = null
            if (targetRepo.isBlank()) {
                _gitHubUpdateError.value = "প্রথমে আপনার GitHub রিপোজিটরি লিংক বা username/repo দিন।"
                return@launch
            }
            if (!connectivityObserver.checkCurrentConnectivity()) {
                _gitHubUpdateError.value = "ইন্টারনেট সংযোগ নেই। আপডেট চেক করতে অনলাইনে থাকুন।"
                return@launch
            }
            _isCheckingAppUpdate.value = true
            val result = gitHubUpdateService.checkForUpdates(
                repoInput = targetRepo,
                token = targetToken,
                installedVersionName = BuildConfig.VERSION_NAME,
                installedVersionCode = BuildConfig.VERSION_CODE
            )
            _isCheckingAppUpdate.value = false
            result.onSuccess { status ->
                _gitHubUpdateStatus.value = status
                _gitHubUpdateError.value = null
                _actionBanner.value = when {
                    status.hasNewRelease && status.apkDownloadUrl != null ->
                        "নতুন আপডেট পাওয়া গেছে: ${status.latestTagName}"
                    status.isBuildRunning ->
                        "GitHub-এ নতুন APK বিল্ড চলছে..."
                    else ->
                        "আপনার অ্যাপটি আপডেটেড (v${BuildConfig.VERSION_NAME})"
                }
            }.onFailure { err ->
                _gitHubUpdateError.value = err.message ?: "GitHub আপডেট চেক করা যায়নি।"
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        voiceEngine.release()
        connectivityObserver.release()
    }

    private companion object {
        const val TAG = "MyraMainVM"
    }
}
