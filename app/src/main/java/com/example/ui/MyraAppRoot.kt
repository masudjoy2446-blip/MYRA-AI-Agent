package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.core.LocalJsonStore
import com.example.core.MyraPreferences
import com.example.core.SettingsDataStore
import com.example.core.authStateFlow
import com.example.data.model.UiState
import com.example.data.repository.MyraFirestoreRepository
import com.example.service.GeminiAiService
import com.example.service.OpenRouterAndWebService
import com.example.service.SystemControlEngine
import com.example.service.VoiceEngine
import com.example.ui.components.MyraFloatingBottomBar
import com.example.ui.components.RoundedBackButton
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.ConnectionsScreen
import com.example.ui.screens.ControlHubScreen
import com.example.ui.screens.GitHubAppUpdateScreen
import com.example.ui.screens.HistoryAndMemoryScreen
import com.example.ui.screens.HomeCompanionScreen
import com.example.ui.screens.LiveVoiceCallScreen
import com.example.ui.screens.PermissionsScreen
import com.example.ui.screens.PersonalDataJsonScreen
import com.example.ui.screens.PersonalityScreen
import com.example.ui.screens.SettingsMainScreen
import com.example.ui.screens.StudioAndResearchScreen
import com.example.ui.screens.VisionAndScreenScreen
import com.example.ui.screens.VoiceAndLanguageScreen
import com.example.ui.theme.MyraTheme
import com.example.viewmodel.ControlAutomationViewModel
import com.example.viewmodel.MyraMainViewModel
import com.example.viewmodel.StudioResearchViewModel
import com.example.viewmodel.VisionScreenViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

const val ROUTE_HOME = "home"
const val ROUTE_CHAT = "chat"
const val ROUTE_HISTORY = "history"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_SETTINGS_CONNECTIONS = "settings_connections"
const val ROUTE_SETTINGS_VOICE = "settings_voice"
const val ROUTE_SETTINGS_PERSONALITY = "settings_personality"
const val ROUTE_SETTINGS_PERMISSIONS = "settings_permissions"
const val ROUTE_SETTINGS_PERSONAL_JSON = "settings_personal_json"
const val ROUTE_SETTINGS_APP_UPDATE = "settings_app_update"
const val ROUTE_VISION = "vision"
const val ROUTE_SCREEN_ANALYSIS = "screen_analysis"
const val ROUTE_CONTROL = "control"
const val ROUTE_STUDIO = "studio"

private data class MyraRailItem(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val MYRA_RAIL_ITEMS = listOf(
    MyraRailItem(ROUTE_HOME, R.string.nav_home, Icons.Rounded.Home, Icons.Outlined.Home, "rail_home"),
    MyraRailItem(ROUTE_CHAT, R.string.nav_chat, Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline, "rail_chat"),
    MyraRailItem(ROUTE_HISTORY, R.string.nav_history, Icons.Rounded.History, Icons.Outlined.History, "rail_history"),
    MyraRailItem(ROUTE_SETTINGS, R.string.nav_settings, Icons.Rounded.Settings, Icons.Outlined.Settings, "rail_settings")
)

@Composable
fun MyraAppRoot(
    auth: FirebaseAuth = Firebase.auth,
    launchRequestKey: Int = 0,
    openVoiceRequest: Boolean = false,
    openControlTabRequest: Int = -1,
    onConsumeLaunchRequest: () -> Unit = {}
) {
    val context = LocalContext.current
    val settingsStore = remember(context) { SettingsDataStore(context.applicationContext) }
    val prefs by settingsStore.preferences.collectAsStateWithLifecycle(initialValue = MyraPreferences())
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    var offlineGuestMode by rememberSaveable { mutableStateOf(false) }

    MyraTheme(darkTheme = prefs.darkTheme) {
        val user = currentUser
        if (user == null && !offlineGuestMode) {
            AuthScreen(
                onAuthSuccess = { offlineGuestMode = false },
                onContinueOffline = { offlineGuestMode = true }
            )
        } else {
            val sessionUid = user?.uid ?: "offline_local_user"
            val sessionName = user?.displayName ?: "MYRA User"
            val sessionEmail = user?.email
            val isOfflineGuest = user == null
            key(sessionUid) {
                AuthenticatedMyraShell(
                    currentUserId = sessionUid,
                    displayName = sessionName,
                    email = sessionEmail,
                    isOfflineGuest = isOfflineGuest,
                    onRequestGoogleSignIn = { offlineGuestMode = false },
                    settingsStore = settingsStore,
                    launchRequestKey = launchRequestKey,
                    openVoiceRequest = openVoiceRequest,
                    openControlTabRequest = openControlTabRequest,
                    onConsumeLaunchRequest = onConsumeLaunchRequest
                )
            }
        }
    }
}

@Composable
private fun AuthenticatedMyraShell(
    currentUserId: String,
    displayName: String,
    email: String?,
    isOfflineGuest: Boolean,
    onRequestGoogleSignIn: () -> Unit,
    settingsStore: SettingsDataStore,
    launchRequestKey: Int = 0,
    openVoiceRequest: Boolean = false,
    openControlTabRequest: Int = -1,
    onConsumeLaunchRequest: () -> Unit = {}
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val sharedGeminiService = remember(settingsStore) { GeminiAiService(settingsStore) }
    val sharedSystemControl = remember(appContext) { SystemControlEngine(appContext) }
    val sharedWebService = remember { OpenRouterAndWebService() }

    val mainViewModel: MyraMainViewModel = viewModel(
        key = "main_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val jsonStore = LocalJsonStore.getInstance(app)
                val repo = if (isOfflineGuest) {
                    null
                } else {
                    MyraFirestoreRepository(FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id)))
                }
                MyraMainViewModel(
                    appContext = app,
                    currentUserId = currentUserId,
                    displayName = displayName,
                    email = email,
                    repository = repo,
                    geminiService = sharedGeminiService,
                    openRouterService = sharedWebService,
                    voiceEngine = VoiceEngine.getInstance(app),
                    systemControl = sharedSystemControl,
                    settingsStore = settingsStore,
                    localJsonStore = jsonStore
                )
            }
        }
    )

    val visionViewModel: VisionScreenViewModel = viewModel(
        key = "vision_$currentUserId",
        factory = viewModelFactory {
            initializer { VisionScreenViewModel(sharedGeminiService) }
        }
    )

    val controlViewModel: ControlAutomationViewModel = viewModel(
        key = "control_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val jsonStore = LocalJsonStore.getInstance(app)
                val repo = if (isOfflineGuest) {
                    null
                } else {
                    MyraFirestoreRepository(FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id)))
                }
                ControlAutomationViewModel(
                    currentUserId = currentUserId,
                    repository = repo,
                    systemControl = sharedSystemControl,
                    geminiService = sharedGeminiService,
                    voiceEngine = VoiceEngine.getInstance(app),
                    localJsonStore = jsonStore,
                    appContext = app
                )
            }
        }
    )

    val studioViewModel: StudioResearchViewModel = viewModel(
        key = "studio_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val jsonStore = LocalJsonStore.getInstance(app)
                val repo = if (isOfflineGuest) {
                    null
                } else {
                    MyraFirestoreRepository(FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id)))
                }
                StudioResearchViewModel(
                    currentUserId = currentUserId,
                    repository = repo,
                    geminiService = sharedGeminiService,
                    webService = sharedWebService,
                    systemControl = sharedSystemControl,
                    localJsonStore = jsonStore
                )
            }
        }
    )

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_HOME

    val isLiveCallScreenOpen by mainViewModel.isLiveCallScreenOpen.collectAsStateWithLifecycle()
    val isVoiceSessionActive by mainViewModel.isVoiceSessionActive.collectAsStateWithLifecycle()
    var requestedControlSubTab by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(launchRequestKey, openVoiceRequest, openControlTabRequest) {
        if (openVoiceRequest) {
            if (isVoiceSessionActive) {
                mainViewModel.openLiveCallScreen()
            } else {
                mainViewModel.toggleVoiceListening()
            }
            onConsumeLaunchRequest()
        } else if (openControlTabRequest in 0..6) {
            requestedControlSubTab = openControlTabRequest
            navController.navigate(ROUTE_CONTROL) {
                launchSingleTop = true
            }
            onConsumeLaunchRequest()
        }
    }

    BackHandler(enabled = isLiveCallScreenOpen) {
        mainViewModel.minimizeLiveCallScreen()
    }

    fun navigateTopTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val activeTabKey = when (currentRoute) {
        ROUTE_HOME -> "home"
        ROUTE_CHAT -> "chat"
        ROUTE_HISTORY -> "history"
        ROUTE_SETTINGS,
        ROUTE_SETTINGS_CONNECTIONS,
        ROUTE_SETTINGS_VOICE,
        ROUTE_SETTINGS_PERSONALITY,
        ROUTE_SETTINGS_PERMISSIONS,
        ROUTE_SETTINGS_PERSONAL_JSON,
        ROUTE_SETTINGS_APP_UPDATE -> "settings"
        else -> "home"
    }

    val showBottomBar = currentRoute in setOf(
        ROUTE_HOME,
        ROUTE_CHAT,
        ROUTE_HISTORY,
        ROUTE_SETTINGS,
        ROUTE_SETTINGS_CONNECTIONS,
        ROUTE_SETTINGS_VOICE,
        ROUTE_SETTINGS_PERSONALITY,
        ROUTE_SETTINGS_PERMISSIONS,
        ROUTE_SETTINGS_PERSONAL_JSON,
        ROUTE_SETTINGS_APP_UPDATE
    )

    Box(modifier = Modifier.fillMaxSize()) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp
        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val bottomInset = if (!useRail && showBottomBar) {
            PaddingValues(bottom = navBarBottom + 112.dp)
        } else {
            PaddingValues(bottom = navBarBottom + 16.dp)
        }

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.statusBars
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (useRail) {
                        NavigationRail(
                            modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            MYRA_RAIL_ITEMS.forEach { item ->
                                val selected = activeTabKey == item.route
                                val label = stringResource(item.labelRes)
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTopTab(item.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = label
                                        )
                                    },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag(item.testTag)
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        NavHost(
                            navController = navController,
                            startDestination = ROUTE_HOME
                        ) {
                            composable(ROUTE_HOME) {
                                HomeCompanionScreen(
                                    viewModel = mainViewModel,
                                    onOpenSettings = { navigateTopTab(ROUTE_SETTINGS) },
                                    onOpenChat = { navigateTopTab(ROUTE_CHAT) },
                                    onOpenPersonalJson = { navController.navigate(ROUTE_SETTINGS_PERSONAL_JSON) },
                                    onOpenVision = { navController.navigate(ROUTE_VISION) },
                                    onOpenScreenAnalysis = { navController.navigate(ROUTE_SCREEN_ANALYSIS) },
                                    onOpenControl = { navController.navigate(ROUTE_CONTROL) },
                                    onOpenStudio = { navController.navigate(ROUTE_STUDIO) },
                                    bottomPadding = bottomInset
                                )
                            }
                            composable(ROUTE_CHAT) {
                                ChatScreen(
                                    viewModel = mainViewModel,
                                    bottomBarInset = bottomInset
                                )
                            }
                            composable(ROUTE_HISTORY) {
                                HistoryAndMemoryScreen(
                                    viewModel = mainViewModel,
                                    controlViewModel = controlViewModel,
                                    studioViewModel = studioViewModel,
                                    onOpenPersonalJson = { navController.navigate(ROUTE_SETTINGS_PERSONAL_JSON) },
                                    onOpenControl = { navController.navigate(ROUTE_CONTROL) },
                                    onOpenStudio = { navController.navigate(ROUTE_STUDIO) },
                                    bottomBarInset = bottomInset
                                )
                            }
                            composable(ROUTE_SETTINGS) {
                                SettingsMainScreen(
                                    viewModel = mainViewModel,
                                    userEmail = email,
                                    isOfflineGuest = isOfflineGuest,
                                    onRequestGoogleSignIn = onRequestGoogleSignIn,
                                    onBack = { navigateTopTab(ROUTE_HOME) },
                                    onOpenPersonalJson = { navController.navigate(ROUTE_SETTINGS_PERSONAL_JSON) },
                                    onOpenConnections = { navController.navigate(ROUTE_SETTINGS_CONNECTIONS) },
                                    onOpenVoiceAndLanguage = { navController.navigate(ROUTE_SETTINGS_VOICE) },
                                    onOpenPermissions = { navController.navigate(ROUTE_SETTINGS_PERMISSIONS) },
                                    onOpenHistory = { navigateTopTab(ROUTE_HISTORY) },
                                    onOpenControl = { navController.navigate(ROUTE_CONTROL) },
                                    onOpenVision = { navController.navigate(ROUTE_VISION) },
                                    onOpenStudio = { navController.navigate(ROUTE_STUDIO) },
                                    onOpenAppUpdate = { navController.navigate(ROUTE_SETTINGS_APP_UPDATE) },
                                    bottomBarInset = bottomInset
                                )
                            }
                            composable(ROUTE_SETTINGS_PERSONAL_JSON) {
                                PersonalDataJsonScreen(
                                    viewModel = mainViewModel,
                                    onBack = { navController.popBackStack() },
                                    bottomBarInset = bottomInset
                                )
                            }
                            composable(ROUTE_SETTINGS_CONNECTIONS) {
                                ConnectionsScreen(
                                    viewModel = mainViewModel,
                                    onBack = { navController.popBackStack() },
                                    bottomBarInset = bottomInset
                                )
                            }
                            composable(ROUTE_SETTINGS_VOICE) {
                                VoiceAndLanguageScreen(
                                    viewModel = mainViewModel,
                                    onBack = { navController.popBackStack() },
                                    onOpenPersonality = { navController.navigate(ROUTE_SETTINGS_PERSONALITY) },
                                    onOpenConnections = { navController.navigate(ROUTE_SETTINGS_CONNECTIONS) },
                                    bottomBarInset = bottomInset
                                )
                            }
                            composable(ROUTE_SETTINGS_PERSONALITY) {
                                PersonalityScreen(
                                    viewModel = mainViewModel,
                                    onBack = { navController.popBackStack() },
                                    bottomBarInset = bottomInset
                                )
                            }
                            composable(ROUTE_SETTINGS_PERMISSIONS) {
                                PermissionsScreen(
                                    viewModel = mainViewModel,
                                    onBack = { navController.popBackStack() },
                                    bottomBarInset = bottomInset
                                )
                            }
                            composable(ROUTE_SETTINGS_APP_UPDATE) {
                                GitHubAppUpdateScreen(
                                    viewModel = mainViewModel,
                                    onBack = { navController.popBackStack() },
                                    bottomBarInset = bottomInset
                                )
                            }
                            composable(ROUTE_VISION) {
                                ToolSubScreenContainer(
                                    title = "Vision & Screen Reader",
                                    onBack = { navController.popBackStack() }
                                ) {
                                    VisionAndScreenScreen(visionViewModel, initialTab = 0)
                                }
                            }
                            composable(ROUTE_SCREEN_ANALYSIS) {
                                ToolSubScreenContainer(
                                    title = "Screen Analysis & Reader",
                                    onBack = { navController.popBackStack() }
                                ) {
                                    VisionAndScreenScreen(visionViewModel, initialTab = 1)
                                }
                            }
                            composable(ROUTE_CONTROL) {
                                ToolSubScreenContainer(
                                    title = "Phone Control & Automation",
                                    onBack = { navController.popBackStack() }
                                ) {
                                    ControlHubScreen(controlViewModel, initialSubTab = requestedControlSubTab)
                                }
                            }
                            composable(ROUTE_STUDIO) {
                                ToolSubScreenContainer(
                                    title = "Website Studio & Research",
                                    onBack = { navController.popBackStack() }
                                ) {
                                    StudioAndResearchScreen(studioViewModel)
                                }
                            }
                        }
                    }
                }

                if (!useRail && showBottomBar) {
                    MyraFloatingBottomBar(
                        activeTabKey = activeTabKey,
                        onSelectTab = { key ->
                            when (key) {
                                "home" -> navigateTopTab(ROUTE_HOME)
                                "chat" -> navigateTopTab(ROUTE_CHAT)
                                "history" -> navigateTopTab(ROUTE_HISTORY)
                                "settings" -> navigateTopTab(ROUTE_SETTINGS)
                            }
                        },
                        onCenterOrbClick = {
                            if (isVoiceSessionActive) {
                                mainViewModel.openLiveCallScreen()
                            } else if (currentRoute != ROUTE_HOME) {
                                navigateTopTab(ROUTE_HOME)
                            } else {
                                mainViewModel.toggleVoiceListening()
                            }
                        },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }
    }

    AnimatedVisibility(
        visible = isLiveCallScreenOpen,
        enter = fadeIn() + slideInVertically { it / 10 },
        exit = fadeOut() + slideOutVertically { it / 10 }
    ) {
        LiveVoiceCallOverlayHost(
            mainViewModel = mainViewModel,
            onOpenChatTab = { navigateTopTab(ROUTE_CHAT) },
            onOpenSettingsTab = { navigateTopTab(ROUTE_SETTINGS) }
        )
    }
    }
}

@Composable
private fun LiveVoiceCallOverlayHost(
    mainViewModel: MyraMainViewModel,
    onOpenChatTab: () -> Unit,
    onOpenSettingsTab: () -> Unit
) {
    val shellPrefs by mainViewModel.preferences.collectAsStateWithLifecycle()
    val voiceStatus by mainViewModel.voiceStatus.collectAsStateWithLifecycle()
    val isGenerating by mainViewModel.isGenerating.collectAsStateWithLifecycle()
    val isVoiceMuted by mainViewModel.isVoiceMuted.collectAsStateWithLifecycle()
    val isMicListeningNow by mainViewModel.isMicListeningNow.collectAsStateWithLifecycle()
    val isUserSpeaking by mainViewModel.isUserSpeaking.collectAsStateWithLifecycle()
    val isVoiceTranscribing by mainViewModel.isVoiceTranscribing.collectAsStateWithLifecycle()
    val isVoiceSynthesizing by mainViewModel.isVoiceSynthesizing.collectAsStateWithLifecycle()
    val rmsLevel by mainViewModel.rmsLevel.collectAsStateWithLifecycle()
    val partialTranscript by mainViewModel.partialTranscript.collectAsStateWithLifecycle()
    val voiceError by mainViewModel.voiceError.collectAsStateWithLifecycle()
    val errorBanner by mainViewModel.errorBanner.collectAsStateWithLifecycle()
    val liveNewsArticles by mainViewModel.liveNewsArticles.collectAsStateWithLifecycle()
    val liveNewsTitle by mainViewModel.liveNewsTitle.collectAsStateWithLifecycle()
    val hudHeadlines by mainViewModel.hudHeadlines.collectAsStateWithLifecycle()
    val isLiveCameraOn by mainViewModel.isLiveCameraOn.collectAsStateWithLifecycle()
    val isFrontCamera by mainViewModel.isFrontCamera.collectAsStateWithLifecycle()
    val isScreenSharing by mainViewModel.isScreenSharing.collectAsStateWithLifecycle()
    val dailyTasks by mainViewModel.dailyTasks.collectAsStateWithLifecycle()
    val batteryPercent by mainViewModel.batteryPercent.collectAsStateWithLifecycle()
    val memoriesState by mainViewModel.memoriesState.collectAsStateWithLifecycle()
    val messagesState by mainViewModel.messagesState.collectAsStateWithLifecycle()
    val streamingReply by mainViewModel.streamingReply.collectAsStateWithLifecycle()
    val personalProfile by mainViewModel.personalProfile.collectAsStateWithLifecycle()

    val hudMemories = remember(memoriesState) { (memoriesState as? UiState.Success)?.data.orEmpty() }
    val chatHistory = remember(messagesState) { (messagesState as? UiState.Success)?.data.orEmpty() }
    val latestAssistantReply = remember(streamingReply, chatHistory) {
        streamingReply.ifBlank {
            chatHistory.lastOrNull { it.role == "assistant" }?.content.orEmpty()
        }
    }
    val latestUserUtterance = remember(chatHistory) {
        chatHistory.lastOrNull { it.role == "user" }?.content.orEmpty()
    }

    LiveVoiceCallScreen(
        assistantName = shellPrefs.assistantName,
        isBengali = shellPrefs.voiceLanguageTag.startsWith("bn", ignoreCase = true),
        voiceStatus = voiceStatus,
        isGenerating = isGenerating || isVoiceTranscribing || isVoiceSynthesizing,
        isMuted = isVoiceMuted,
        isMicListeningNow = isMicListeningNow,
        isUserSpeaking = isUserSpeaking,
        rmsLevel = rmsLevel,
        partialTranscript = partialTranscript,
        voiceError = voiceError ?: errorBanner,
        newsArticles = liveNewsArticles,
        newsPanelTitle = liveNewsTitle,
        selectedVoicePreset = shellPrefs.voicePreset,
        isVoiceSynthesizing = isVoiceSynthesizing,
        isLiveCameraOn = isLiveCameraOn,
        isFrontCamera = isFrontCamera,
        isScreenSharing = isScreenSharing,
        batteryPercent = batteryPercent,
        latestTranscriptReply = latestAssistantReply,
        latestUserTranscript = latestUserUtterance,
        hudHeadlines = hudHeadlines,
        dailyTasks = dailyTasks,
        memories = hudMemories,
        personalityId = shellPrefs.personalityId,
        customSoulPrompt = shellPrefs.customPersonalityPrompt,
        ownerNickname = personalProfile.nickname,
        speechRate = shellPrefs.speechRate,
        femaleVoiceLocked = shellPrefs.femaleVoiceLock,
        bengaliOnlyLocked = shellPrefs.bengaliOnlyLock,
        activeEngineBadge = when (shellPrefs.selectedEngine) {
            com.example.core.AiEngine.MARK_HYBRID -> "MARK-OR"
            com.example.core.AiEngine.OPEN_ROUTER -> "OPENROUTER"
            com.example.core.AiEngine.GROQ -> "GROQ"
            else -> "GEMINI"
        },
        onCycleEngine = { mainViewModel.cycleActiveEngine() },
        onCycleSpeechRate = {
            val steps = listOf(0.9f, 1.0f, 1.1f, 1.2f)
            val next = steps.firstOrNull { it > shellPrefs.speechRate + 0.03f } ?: steps.first()
            mainViewModel.setSpeechRate(next)
        },
        onToggleFemaleVoiceLock = {
            mainViewModel.setFemaleVoiceLock(!shellPrefs.femaleVoiceLock)
        },
        onQuickPrompt = { quickPrompt ->
            mainViewModel.sendPrompt(quickPrompt, fromVoice = true)
        },
        onToggleLiveCamera = { mainViewModel.toggleLiveCamera() },
        onSwitchCameraLens = { mainViewModel.switchCameraLens() },
        onStartScreenShare = { resultCode, data -> mainViewModel.startScreenShare(resultCode, data) },
        onStopScreenShare = { mainViewModel.stopScreenShare() },
        onRefreshHeadlines = { mainViewModel.refreshHudStatus(forceHeadlines = true) },
        onAddDailyTask = { title -> mainViewModel.addDailyTask(title) },
        onToggleDailyTask = { taskId -> mainViewModel.toggleDailyTask(taskId) },
        onDeleteDailyTask = { taskId -> mainViewModel.deleteDailyTask(taskId) },
        onAddMemory = { title, content -> mainViewModel.addMemory(title, content, "fact") },
        onLoadSampleMemories = { mainViewModel.loadBuiltInSampleMemories() },
        onToggleMemoryPinned = { mem -> mainViewModel.toggleMemoryPinned(mem) },
        onDeleteMemory = { memId -> mainViewModel.deleteMemory(memId) },
        onUpdateSoulIdentity = { name, pId, customPrompt, nick ->
            mainViewModel.updateSoulIdentity(name, pId, customPrompt, nick)
        },
        onOpenChatTab = onOpenChatTab,
        onOpenSettingsTab = onOpenSettingsTab,
        onSelectVoice = { mainViewModel.setVoicePreset(it) },
        onPreviewVoice = { mainViewModel.previewVoicePreset(it) },
        onDismissNews = { mainViewModel.dismissNewsPanel() },
        onOpenNewsUrl = { url -> mainViewModel.openNewsArticleUrl(url) },
        onToggleLanguage = {
            if (shellPrefs.voiceLanguageTag.startsWith("bn", ignoreCase = true)) {
                mainViewModel.setBengaliOnlyLock(false)
                mainViewModel.setVoiceLanguage("en-US")
            } else {
                mainViewModel.setBengaliOnlyLock(true)
                mainViewModel.setVoiceLanguage("bn-BD")
            }
        },
        onInterruptSpeaking = { mainViewModel.stopSpeaking() },
        onToggleMute = { mainViewModel.toggleVoiceMute() },
        onEndCall = { mainViewModel.endLiveCallSession() },
        onMinimize = { mainViewModel.minimizeLiveCallScreen() },
        onDismissError = { mainViewModel.dismissBanner() }
    )
}

@Composable
private fun ToolSubScreenContainer(
    title: String,
    onBack: () -> Unit,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RoundedBackButton(onClick = onBack, testTag = "tool_back_button")
            Spacer(Modifier.width(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            content()
        }
    }
}
