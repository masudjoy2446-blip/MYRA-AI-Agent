package com.example.viewmodel

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.LocalJsonStore
import com.example.core.PersonalProfileJson
import com.example.core.SettingsDataStore
import com.example.data.model.AutomationWorkflow
import com.example.data.model.ContactEntry
import com.example.data.model.InstalledAppInfo
import com.example.data.model.SmartReplySet
import com.example.data.model.SystemTelemetry
import com.example.data.model.UiState
import com.example.data.model.WorkspaceFile
import com.example.data.repository.MyraFirestoreRepository
import com.example.service.BluetoothPeerController
import com.example.service.CapturedNotificationItem
import com.example.service.GeminiAiService
import com.example.service.IrApplianceCategory
import com.example.service.IrRemoteEngine
import com.example.service.IrTransmitResult
import com.example.service.MyraAccessibilityService
import com.example.service.MyraFloatingBubbleService
import com.example.service.MyraHomeWidgetProvider
import com.example.service.MyraNotificationListenerService
import com.example.service.MyraSceneEngine
import com.example.service.MyraSceneItem
import com.example.service.PcHidController
import com.example.service.PcHidState
import com.example.service.PcMacroChainItem
import com.example.service.PcMacroRecorderState
import com.example.service.PcMacroWorkflow
import com.example.service.PeerLinkState
import com.example.service.SavedCustomIrButton
import com.example.service.SmartTvBrandType
import com.example.service.SystemControlEngine
import com.example.service.TaskScheduler
import com.example.service.VoiceEngine
import com.example.service.WifiLanRemoteController
import com.example.service.WifiLinkState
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
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class IrAutoScanState(
    val isScanning: Boolean = false,
    val isPaused: Boolean = false,
    val category: IrApplianceCategory = IrApplianceCategory.TV,
    val isDeviceCurrentlyOn: Boolean = false,
    val testActionLabel: String = "",
    val currentBrandId: String = "",
    val currentBrandName: String = "",
    val currentCodeSet: Int = 1,
    val stepIndex: Int = 0,
    val totalSteps: Int = 0,
    val statusText: String = "",
    val lastMatchedBrandId: String? = null,
    val lastMatchedBrandName: String? = null,
    val lastMatchedCodeSet: Int = 1
)

class ControlAutomationViewModel(
    private val currentUserId: String,
    private val repository: MyraFirestoreRepository?,
    private val systemControl: SystemControlEngine,
    private val geminiService: GeminiAiService,
    private val voiceEngine: VoiceEngine,
    private val localJsonStore: LocalJsonStore? = null,
    private val appContext: Context? = null
) : ViewModel() {

    private val cloudWorkflowsFlow = repository?.observeWorkflows(currentUserId)
        ?.onEach { list ->
            if (list.isNotEmpty()) {
                localJsonStore?.syncWorkflowsFromCloud(list)
            }
        }
        ?.catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            Log.w(TAG, "Workflow stream fallback to local JSON", fsErr ?: error)
            emit(localJsonStore?.cachedWorkflows?.value.orEmpty())
        }
        ?: flowOf(emptyList())

    val workflowsState: StateFlow<UiState<List<AutomationWorkflow>>> = combine(
        localJsonStore?.cachedWorkflows ?: flowOf(emptyList()),
        cloudWorkflowsFlow
    ) { localList, cloudList ->
        val merged = LinkedHashMap<String, AutomationWorkflow>()
        cloudList.forEach { wf ->
            if (wf.id.isNotBlank()) merged[wf.id] = wf
        }
        localList.forEach { localWf ->
            val duplicate = merged.values.any {
                it.id == localWf.id ||
                    (it.name == localWf.name && it.actionType == localWf.actionType && it.actionParam == localWf.actionParam)
            }
            if (!duplicate && localWf.id.isNotBlank()) {
                merged[localWf.id] = localWf
            }
        }
        UiState.Success(merged.values.toList()) as UiState<List<AutomationWorkflow>>
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = UiState.Success(localJsonStore?.cachedWorkflows?.value.orEmpty())
    )

    private var currentBrightness = 0.75f

    private val _telemetry = MutableStateFlow(SystemTelemetry())
    val telemetry: StateFlow<SystemTelemetry> = _telemetry.asStateFlow()

    private val _clipboardText = MutableStateFlow("")
    val clipboardText: StateFlow<String> = _clipboardText.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _currentFolder = MutableStateFlow("")
    val currentFolder: StateFlow<String> = _currentFolder.asStateFlow()

    private val _workspaceFiles = MutableStateFlow<List<WorkspaceFile>>(emptyList())
    val workspaceFiles: StateFlow<List<WorkspaceFile>> = _workspaceFiles.asStateFlow()

    private val _fileAnalysis = MutableStateFlow<UiState<String>?>(null)
    val fileAnalysis: StateFlow<UiState<String>?> = _fileAnalysis.asStateFlow()

    private val _contacts = MutableStateFlow<List<ContactEntry>>(emptyList())
    val contacts: StateFlow<List<ContactEntry>> = _contacts.asStateFlow()

    private val _smartReplies = MutableStateFlow<UiState<SmartReplySet>?>(null)
    val smartReplies: StateFlow<UiState<SmartReplySet>?> = _smartReplies.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    val irEngine: IrRemoteEngine? = appContext?.let { IrRemoteEngine.getInstance(it) }

    private val _irLastResult = MutableStateFlow<IrTransmitResult?>(null)
    val irLastResult: StateFlow<IrTransmitResult?> = _irLastResult.asStateFlow()

    private val _savedCustomIrButtons = MutableStateFlow(irEngine?.getSavedCustomButtons().orEmpty())
    val savedCustomIrButtons: StateFlow<List<SavedCustomIrButton>> = _savedCustomIrButtons.asStateFlow()

    val pcHid: PcHidController? = appContext?.let { PcHidController.getInstance(it) }
    val bluetoothPeer: BluetoothPeerController? = appContext?.let { BluetoothPeerController.getInstance(it) }
    val wifiRemote: WifiLanRemoteController? = appContext?.let { WifiLanRemoteController.getInstance(it) }
    val sceneEngine: MyraSceneEngine? = appContext?.let { MyraSceneEngine.getInstance(it) }

    val scenes: StateFlow<List<MyraSceneItem>> = sceneEngine?.scenes
        ?: MutableStateFlow<List<MyraSceneItem>>(emptyList()).asStateFlow()

    val isBubbleRunning: StateFlow<Boolean> = MyraFloatingBubbleService.isRunning
    val capturedNotifications: StateFlow<List<CapturedNotificationItem>> =
        MyraNotificationListenerService.recentNotifications
    val isNotifListenerConnected: StateFlow<Boolean> =
        MyraNotificationListenerService.isServiceConnected
    val autoSpeakNotifications: StateFlow<Boolean> =
        MyraNotificationListenerService.autoSpeakEnabled

    private val _irScanState = MutableStateFlow(IrAutoScanState())
    val irScanState: StateFlow<IrAutoScanState> = _irScanState.asStateFlow()
    private var irScanJob: Job? = null

    val hidState: StateFlow<PcHidState> = pcHid?.state
        ?: MutableStateFlow(PcHidState()).asStateFlow()
    val macroState: StateFlow<PcMacroRecorderState> = pcHid?.macroState
        ?: MutableStateFlow(PcMacroRecorderState()).asStateFlow()
    val savedMacros: StateFlow<List<PcMacroWorkflow>> = pcHid?.savedMacros
        ?: MutableStateFlow<List<PcMacroWorkflow>>(emptyList()).asStateFlow()
    val macroChain: StateFlow<List<PcMacroChainItem>> = pcHid?.macroChain
        ?: MutableStateFlow<List<PcMacroChainItem>>(emptyList()).asStateFlow()

    private val _requestedBtRemoteMode = MutableStateFlow<Int?>(null)
    val requestedBtRemoteMode: StateFlow<Int?> = _requestedBtRemoteMode.asStateFlow()

    fun requestBtRemoteMode(mode: Int) {
        _requestedBtRemoteMode.value = mode
    }

    fun consumeRequestedBtRemoteMode(): Int? {
        val current = _requestedBtRemoteMode.value
        _requestedBtRemoteMode.value = null
        return current
    }

    init {
        refreshApps()
        refreshFiles()
        viewModelScope.launch(Dispatchers.IO) {
            pcHid?.refreshState()
            bluetoothPeer?.refreshPairedDevices()
            wifiRemote?.refreshNetworkInfo()
        }
        viewModelScope.launch {
            _clipboardText.value = systemControl.readClipboard()
        }
        viewModelScope.launch {
            while (isActive) {
                _telemetry.value = withContext(Dispatchers.IO) {
                    systemControl.readTelemetry(currentBrightness)
                }
                delay(5000L)
            }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun reportPcStatus(message: String) {
        if (message.isNotBlank()) {
            _statusMessage.value = message
        }
    }

    fun clearIrLastResult() {
        _irLastResult.value = null
    }

    fun sendIrButton(
        category: IrApplianceCategory,
        brandId: String,
        action: String,
        codeSet: Int = 1
    ) {
        val engine = irEngine ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                engine.sendButtonCommand(category, brandId, action, codeSet = codeSet)
            }
            _irLastResult.value = res
            _statusMessage.value = res.message
        }
    }

    fun sendAcIrState(
        brandId: String,
        powerOn: Boolean,
        tempC: Int,
        mode: String,
        fanSpeed: String,
        swing: Boolean,
        codeSet: Int = 1,
        turbo: Boolean = false,
        sleep: Boolean = false,
        eco: Boolean = false,
        lightDisplay: Boolean = true,
        timerHours: Int = 0
    ) {
        val engine = irEngine ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                engine.sendAcState(
                    brandId = brandId,
                    powerOn = powerOn,
                    tempC = tempC,
                    mode = mode,
                    fanSpeed = fanSpeed,
                    swing = swing,
                    codeSet = codeSet,
                    turbo = turbo,
                    sleep = sleep,
                    eco = eco,
                    lightDisplay = lightDisplay,
                    timerHours = timerHours
                )
            }
            _irLastResult.value = res
            _statusMessage.value = res.message
        }
    }

    fun sendCustomIrHex(addressHex: String, commandHex: String, frequencyHz: Int = 38000) {
        sendCustomIrPattern("NEC", addressHex, commandHex, "", frequencyHz)
    }

    fun sendCustomIrPattern(
        mode: String,
        addressHex: String,
        commandHex: String,
        rawPayload: String,
        frequencyHz: Int = 38000
    ) {
        val engine = irEngine ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                engine.sendCustomButtonPattern(
                    mode = mode,
                    addressHex = addressHex,
                    commandHex = commandHex,
                    rawPayload = rawPayload,
                    frequencyHz = frequencyHz
                )
            }
            _irLastResult.value = res
            _statusMessage.value = res.message
        }
    }

    fun saveCustomIrButton(
        name: String,
        addressHex: String,
        commandHex: String,
        frequencyHz: Int = 38000,
        mode: String = "NEC",
        rawPayload: String = ""
    ) {
        val engine = irEngine ?: return
        val (ok, msg) = engine.saveCustomButton(name, addressHex, commandHex, frequencyHz, mode, rawPayload)
        _savedCustomIrButtons.value = engine.getSavedCustomButtons()
        _irLastResult.value = IrTransmitResult(success = ok, message = msg)
        _statusMessage.value = msg
    }

    fun deleteCustomIrButton(id: String) {
        val engine = irEngine ?: return
        engine.deleteCustomButton(id)
        _savedCustomIrButtons.value = engine.getSavedCustomButtons()
        _statusMessage.value = "Removed saved IR button."
    }

    fun getPreferredIrProfile(category: IrApplianceCategory): Pair<String, Int>? {
        return irEngine?.getPreferredProfile(category)
    }

    fun savePreferredIrProfile(category: IrApplianceCategory, brandId: String, codeSet: Int) {
        irEngine?.savePreferredProfile(category, brandId, codeSet)
    }

    private fun resolveAutoScanAction(
        category: IrApplianceCategory,
        isDeviceCurrentlyOn: Boolean
    ): Pair<String, String> {
        return when (category) {
            IrApplianceCategory.TV -> if (isDeviceCurrentlyOn) {
                "vol_up" to "ভলিউম আপ (VOL+)"
            } else {
                "power" to "পাওয়ার অন (Power ON)"
            }
            IrApplianceCategory.AC -> if (isDeviceCurrentlyOn) {
                "temp_up" to "তাপমাত্রা পরিবর্তন (25°C)"
            } else {
                "power_on" to "এসি চালু (Power ON 24°C)"
            }
            IrApplianceCategory.FAN -> if (isDeviceCurrentlyOn) {
                "speed_up" to "ফ্যান স্পিড আপ (Speed+)"
            } else {
                "power" to "ফ্যান অন (Power ON)"
            }
            IrApplianceCategory.STB_AUDIO -> if (isDeviceCurrentlyOn) {
                "vol_up" to "ভলিউম আপ (VOL+)"
            } else {
                "power" to "পাওয়ার অন (Power ON)"
            }
            IrApplianceCategory.PROJECTOR -> if (isDeviceCurrentlyOn) {
                "vol_up" to "ভলিউম আপ (VOL+)"
            } else {
                "power" to "পাওয়ার অন (Power ON)"
            }
            IrApplianceCategory.RGB_LIGHT -> if (isDeviceCurrentlyOn) {
                "bright_up" to "আলো বাড়ানো (Bright+)"
            } else {
                "on" to "লাইট অন (Light ON)"
            }
            IrApplianceCategory.CAMERA -> if (isDeviceCurrentlyOn) {
                "shutter_2s" to "২-সেকেন্ড শাটার"
            } else {
                "shutter" to "শাটার ট্রিগার"
            }
            IrApplianceCategory.CUSTOM -> "power" to "কাস্টম সিগন্যাল"
        }
    }

    fun startIrAutoScan(
        category: IrApplianceCategory,
        isDeviceCurrentlyOn: Boolean = false,
        startIndex: Int = 0
    ) {
        val engine = irEngine ?: return
        val candidates = engine.getAutoScanCandidates(category)
        if (candidates.isEmpty()) {
            _statusMessage.value = "${category.bengaliLabel} ক্যাটাগরির জন্য অটো স্ক্যান প্রিসেট নেই।"
            return
        }
        val (action, actionLabel) = resolveAutoScanAction(category, isDeviceCurrentlyOn)
        val safeStart = startIndex.coerceIn(0, candidates.lastIndex)

        irScanJob?.cancel()
        irScanJob = viewModelScope.launch {
            var idx = safeStart
            while (idx < candidates.size && isActive) {
                while (_irScanState.value.isPaused && isActive) {
                    delay(200L)
                }
                if (!isActive) break
                val c = candidates[idx]
                _irScanState.value = _irScanState.value.copy(
                    isScanning = true,
                    isPaused = false,
                    category = category,
                    isDeviceCurrentlyOn = isDeviceCurrentlyOn,
                    testActionLabel = actionLabel,
                    currentBrandId = c.brandId,
                    currentBrandName = c.brandName,
                    currentCodeSet = c.codeSet,
                    stepIndex = idx + 1,
                    totalSteps = candidates.size,
                    statusText = "${c.brandName} (Code #${c.codeSet}) • $actionLabel পাঠানো হচ্ছে..."
                )
                val res = withContext(Dispatchers.IO) {
                    engine.sendButtonCommand(category, c.brandId, action, codeSet = c.codeSet)
                }
                _irLastResult.value = res
                if (!res.success) {
                    _irScanState.value = _irScanState.value.copy(
                        isScanning = false,
                        isPaused = false,
                        statusText = res.message
                    )
                    _statusMessage.value = res.message
                    return@launch
                }
                delay(1600L)
                idx++
            }
            _irScanState.value = _irScanState.value.copy(
                isScanning = false,
                isPaused = false,
                statusText = "সব ${candidates.size}টি সিগন্যাল টেস্ট শেষ হয়েছে। আবার চেষ্টা করুন।"
            )
        }
    }

    fun togglePauseIrAutoScan() {
        val cur = _irScanState.value
        if (!cur.isScanning) return
        val nextPaused = !cur.isPaused
        _irScanState.value = cur.copy(
            isPaused = nextPaused,
            statusText = if (nextPaused) {
                "পজ করা হয়েছে (${cur.currentBrandName} • Code #${cur.currentCodeSet})"
            } else {
                "আবার চালু হচ্ছে..."
            }
        )
    }

    fun stepIrAutoScan(delta: Int) {
        val cur = _irScanState.value
        val engine = irEngine ?: return
        val candidates = engine.getAutoScanCandidates(cur.category)
        if (candidates.isEmpty()) return
        val currentIdx = (cur.stepIndex - 1).coerceIn(0, candidates.lastIndex)
        val nextIdx = (currentIdx + delta).coerceIn(0, candidates.lastIndex)
        startIrAutoScan(
            category = cur.category,
            isDeviceCurrentlyOn = cur.isDeviceCurrentlyOn,
            startIndex = nextIdx
        )
    }

    fun stopIrAutoScan(matched: Boolean = false) {
        irScanJob?.cancel()
        irScanJob = null
        val cur = _irScanState.value
        if (matched && cur.currentBrandId.isNotBlank()) {
            irEngine?.savePreferredProfile(cur.category, cur.currentBrandId, cur.currentCodeSet)
        }
        val msg = if (matched && cur.currentBrandName.isNotBlank()) {
            "ম্যাচ ও সেভ হয়েছে: ${cur.currentBrandName} • Code #${cur.currentCodeSet}!"
        } else {
            "অটো স্ক্যান বন্ধ করা হয়েছে।"
        }
        _irScanState.value = cur.copy(
            isScanning = false,
            isPaused = false,
            statusText = msg,
            lastMatchedBrandId = if (matched) cur.currentBrandId else cur.lastMatchedBrandId,
            lastMatchedBrandName = if (matched) cur.currentBrandName else cur.lastMatchedBrandName,
            lastMatchedCodeSet = if (matched) cur.currentCodeSet else cur.lastMatchedCodeSet
        )
        _statusMessage.value = msg
    }

    fun connectSmartTvManual(ipAddress: String, brandType: SmartTvBrandType) {
        wifiRemote?.connectSmartTvManual(ipAddress, brandType)
    }

    fun disconnectSmartTv() {
        wifiRemote?.disconnect()
    }

    fun runScene(sceneIdOrName: String) {
        val engine = sceneEngine ?: return
        viewModelScope.launch {
            val msg = withContext(Dispatchers.IO) {
                engine.runScene(sceneIdOrName)
            }
            _statusMessage.value = msg
        }
    }

    fun saveCustomScene(
        name: String,
        tvAction: String,
        acAction: String,
        acTempC: Int,
        fanAction: String,
        rgbAction: String,
        phoneVolumePercent: Int?,
        readNotifications: Boolean
    ) {
        val engine = sceneEngine ?: return
        val (_, msg) = engine.saveCustomScene(
            name = name,
            tvAction = tvAction,
            acAction = acAction,
            acTempC = acTempC,
            fanAction = fanAction,
            rgbAction = rgbAction,
            phoneVolumePercent = phoneVolumePercent,
            readNotifications = readNotifications
        )
        _statusMessage.value = msg
    }

    fun deleteScene(sceneId: String) {
        sceneEngine?.deleteScene(sceneId)
        _statusMessage.value = "Removed custom scene."
    }

    fun pinHomeWidget(context: Context) {
        val (_, msg) = MyraHomeWidgetProvider.requestPinWidget(context)
        _statusMessage.value = msg
    }

    fun toggleFloatingBubble(context: Context, enabled: Boolean) {
        if (enabled) {
            val (_, msg) = MyraFloatingBubbleService.start(context)
            _statusMessage.value = msg
        } else {
            MyraFloatingBubbleService.stop(context)
            _statusMessage.value = "Floating Voice Bubble stopped."
        }
    }

    fun setAutoSpeakNotifications(enabled: Boolean) {
        val ctx = appContext ?: return
        MyraNotificationListenerService.setAutoSpeakEnabled(ctx, enabled)
        _statusMessage.value = if (enabled) {
            "Smart Notification Auto-Read enabled."
        } else {
            "Smart Notification Auto-Read paused."
        }
    }

    fun readRecentNotificationsAloud(isBengali: Boolean = true) {
        val summary = MyraNotificationListenerService.buildSummaryForSpeech(isBengali)
        _statusMessage.value = summary
        voiceEngine.speak(summary)
    }

    fun replyToCapturedNotification(key: String?, replyText: String) {
        val ctx = appContext ?: return
        val (_, msg) = MyraNotificationListenerService.replyToNotification(ctx, key, replyText)
        _statusMessage.value = msg
    }

    fun transferProfileToPeer(includeApiKeysAndSettings: Boolean) {
        val peer = bluetoothPeer ?: return
        val profile = localJsonStore?.personalProfile?.value ?: PersonalProfileJson()
        viewModelScope.launch {
            val prefs = if (includeApiKeysAndSettings && appContext != null) {
                SettingsDataStore(appContext).preferences.first()
            } else null
            val ok = peer.sendProfileTransfer(
                profile = profile,
                prefs = prefs,
                includeApiKeysAndSettings = includeApiKeysAndSettings
            )
            if (!ok) {
                _statusMessage.value = peer.statusNote.value ?: "Connect to second Android phone via Bluetooth first."
            }
        }
    }

    private fun refreshTelemetryAsync() {
        viewModelScope.launch(Dispatchers.IO) {
            _telemetry.value = systemControl.readTelemetry(currentBrightness)
        }
    }

    fun setMediaVolume(value: Int) {
        systemControl.setStreamVolume(AudioManager.STREAM_MUSIC, value)
        refreshTelemetryAsync()
    }

    fun setRingVolume(value: Int) {
        systemControl.setStreamVolume(AudioManager.STREAM_RING, value)
        refreshTelemetryAsync()
    }

    fun setAlarmVolume(value: Int) {
        systemControl.setStreamVolume(AudioManager.STREAM_ALARM, value)
        refreshTelemetryAsync()
    }

    fun setBrightness(activity: Activity?, level: Float) {
        currentBrightness = level.coerceIn(0.05f, 1.0f)
        systemControl.applyWindowBrightness(activity, currentBrightness)
        refreshTelemetryAsync()
    }

    fun refreshClipboard() {
        _clipboardText.value = systemControl.readClipboard()
    }

    fun copyToClipboard(label: String, text: String) {
        systemControl.writeClipboard(label, text)
        _clipboardText.value = text
        _statusMessage.value = "Copied to clipboard."
    }

    fun clearClipboard() {
        systemControl.clearClipboard()
        _clipboardText.value = ""
        _statusMessage.value = "Clipboard cleared."
    }

    fun summarizeClipboardWithAi() {
        val text = systemControl.readClipboard()
        _clipboardText.value = text
        if (text.isBlank()) {
            _statusMessage.value = "Clipboard is empty."
            return
        }
        viewModelScope.launch {
            _fileAnalysis.value = UiState.Loading
            try {
                val res = geminiService.analyzeFileContent("Clipboard Snippet", text)
                _fileAnalysis.value = UiState.Success(res)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _fileAnalysis.value = UiState.Error(e.localizedMessage ?: "Failed to analyze clipboard.")
            }
        }
    }

    fun runWindowGlobalAction(action: Int, label: String) {
        val ok = MyraAccessibilityService.runGlobalAction(action)
        _statusMessage.value = if (ok) {
            "Executed window action: $label"
        } else {
            "Enable MYRA Accessibility Service in Vision -> Screen tab for global window actions."
        }
    }

    fun injectKeyboardText(text: String) {
        if (text.isBlank()) return
        val ok = MyraAccessibilityService.performTextInput(text)
        _statusMessage.value = if (ok) {
            "Typed text into active focused field."
        } else {
            "No active editable field found (enable Accessibility Service and focus an input box)."
        }
    }

    fun swipeScreen(direction: String) {
        val ok = MyraAccessibilityService.swipeDirection(direction)
        _statusMessage.value = if (ok) {
            "Executed pointer swipe: $direction"
        } else {
            "Enable MYRA Accessibility Service for pointer gesture automation."
        }
    }

    fun tapScreenCenter() {
        val ok = MyraAccessibilityService.tapCenter()
        _statusMessage.value = if (ok) {
            "Executed center screen tap."
        } else {
            "Enable MYRA Accessibility Service for pointer tap automation."
        }
    }

    fun refreshApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val apps = systemControl.listLaunchableApps()
            _installedApps.value = apps
        }
    }

    fun launchApp(query: String) {
        val ok = systemControl.launchAppByNameOrPackage(query)
        _statusMessage.value = if (ok) "Launched $query" else "App '$query' not found."
    }

    fun launchQuickShortcut(shortcutId: String, preferConnectedRemote: Boolean = true) {
        val clean = shortcutId.trim()
        val wifiState = wifiRemote?.linkState?.value
        val btPeerState = bluetoothPeer?.linkState?.value
        val hidReady = pcHid?.state?.value?.isReadyToSend == true

        if (preferConnectedRemote) {
            if (wifiRemote != null && wifiState == WifiLinkState.CONNECTED_CONTROLLER) {
                wifiRemote.sendOpenApp(clean)
                val targetName = wifiRemote.connectedDevice.value?.name ?: "Wi-Fi device"
                _statusMessage.value = "Opening $clean on connected device ($targetName)"
                return
            }
            if (wifiRemote != null && wifiState == WifiLinkState.CONNECTED_CAST_TV) {
                if (clean.equals("youtube", ignoreCase = true)) {
                    wifiRemote.sendPlayYouTube("")
                    _statusMessage.value = "Launching YouTube on ${wifiRemote.connectedDevice.value?.name ?: "Wi-Fi TV"}"
                } else {
                    _statusMessage.value = "${wifiRemote.connectedDevice.value?.name ?: "Cast TV"} only supports YouTube over Wi-Fi Cast. Connect MYRA Peer or Bluetooth Remote for $clean."
                }
                return
            }
            if (bluetoothPeer != null && btPeerState == PeerLinkState.CONNECTED_CONTROLLER) {
                bluetoothPeer.sendOpenApp(clean)
                val targetName = bluetoothPeer.connectedPeerName.value ?: "Bluetooth device"
                _statusMessage.value = "Opening $clean on connected device ($targetName)"
                return
            }
            if (pcHid != null && hidReady) {
                _statusMessage.value = pcHid.launchQuickAppOnConnectedHost(clean)
                return
            }

            val connectedWifiDev = wifiRemote?.connectedDevice?.value
            val hasAudioOnlyBt = bluetoothPeer?.connectedAudioAddresses?.value?.isNotEmpty() == true
            _statusMessage.value = when {
                hasAudioOnlyBt -> "Bluetooth Audio only — connect a Phone/PC/TV via 'MYRA', 'Remote', or Wi-Fi above to open $clean on that device."
                connectedWifiDev != null -> "${connectedWifiDev.name} has no MYRA Receiver active — start MYRA Wi-Fi Receiver on the target device or connect via Bluetooth Remote."
                else -> "কোনো ডিভাইস কানেক্ট করা নেই! আগে উপরের লিস্ট থেকে ডিভাইস কানেক্ট করুন (এই ফোনে খুলতে 'This Phone' টগল করুন)।"
            }
            return
        }

        val ok = systemControl.launchAppByNameOrPackage(clean)
        if (!ok && clean.equals("phone", ignoreCase = true)) {
            systemControl.dialPhone("")
            _statusMessage.value = "Opened Phone Dialer on this phone"
            return
        }
        _statusMessage.value = if (ok) "Opened $clean on this phone" else "$clean app is not installed on this device."
    }

    fun closeApp(query: String) {
        _statusMessage.value = systemControl.closeOrMinimizeApp(query)
    }

    // --- Automation Workflows ---
    fun createWorkflow(
        name: String,
        triggerType: String,
        voicePhrase: String,
        scheduleTime: String,
        actionType: String,
        actionParam: String
    ) {
        viewModelScope.launch {
            val existingCount = localJsonStore?.cachedWorkflows?.value?.size ?: 0
            val resolvedName = name.trim().ifBlank {
                actionParam.trim().takeIf { it.isNotBlank() }?.let { "$actionType: $it" }
                    ?: "Workflow ${existingCount + 1}"
            }
            val resolvedPhrase = voicePhrase.trim().ifBlank { resolvedName.lowercase() }
            val newWorkflow = AutomationWorkflow(
                id = "wf_${System.currentTimeMillis()}",
                userId = currentUserId,
                name = resolvedName,
                triggerType = triggerType,
                voicePhrase = resolvedPhrase,
                scheduleTime = scheduleTime,
                actionType = actionType,
                actionParam = actionParam.trim(),
                enabled = true
            )
            localJsonStore?.addLocalWorkflow(newWorkflow)
            if (triggerType == "scheduled" && appContext != null) {
                TaskScheduler.scheduleWorkflow(appContext, newWorkflow)
            }
            if (repository != null) {
                repository.addWorkflow(
                    userId = currentUserId,
                    name = resolvedName,
                    triggerType = triggerType,
                    voicePhrase = resolvedPhrase,
                    scheduleTime = scheduleTime,
                    actionType = actionType,
                    actionParam = actionParam.trim()
                ).onSuccess {
                    _statusMessage.value = if (triggerType == "scheduled") {
                        "Scheduled '$resolvedName' for $scheduleTime daily."
                    } else {
                        "Workflow '$resolvedName' saved."
                    }
                }.onFailure {
                    _statusMessage.value = "Workflow '$resolvedName' saved locally."
                }
            } else {
                _statusMessage.value = if (triggerType == "scheduled") {
                    "Scheduled '$resolvedName' locally for $scheduleTime."
                } else {
                    "Workflow '$resolvedName' saved locally."
                }
            }
        }
    }

    fun toggleWorkflow(workflow: AutomationWorkflow) {
        viewModelScope.launch {
            val nextEnabled = !workflow.enabled
            localJsonStore?.toggleLocalWorkflow(workflow.id, nextEnabled)
            if (appContext != null) {
                if (nextEnabled && workflow.triggerType == "scheduled") {
                    TaskScheduler.scheduleWorkflow(appContext, workflow.copy(enabled = true))
                } else {
                    TaskScheduler.cancelWorkflow(appContext, workflow.id)
                }
            }
            repository?.toggleWorkflowEnabled(currentUserId, workflow.id, nextEnabled)
        }
    }

    fun deleteWorkflow(workflowId: String) {
        viewModelScope.launch {
            localJsonStore?.deleteLocalWorkflow(workflowId)
            appContext?.let { TaskScheduler.cancelWorkflow(it, workflowId) }
            repository?.deleteWorkflow(currentUserId, workflowId)
        }
    }

    fun executeWorkflow(workflow: AutomationWorkflow) {
        viewModelScope.launch {
            localJsonStore?.incrementLocalWorkflowRunCount(workflow.id)
            repository?.incrementWorkflowRunCount(currentUserId, workflow.id)
            when (workflow.actionType) {
                "open_app" -> {
                    val ok = systemControl.launchAppByNameOrPackage(workflow.actionParam)
                    _statusMessage.value = if (ok) "Opened ${workflow.actionParam}" else "Could not open ${workflow.actionParam}"
                }
                "close_app" -> {
                    _statusMessage.value = systemControl.closeOrMinimizeApp(workflow.actionParam)
                }
                "youtube_play" -> {
                    val resultMsg = systemControl.automateYouTubeSearchScrollAndPlay(
                        query = workflow.actionParam.ifBlank { workflow.name },
                        scrollDownSteps = 1,
                        autoPlay = true
                    )
                    _statusMessage.value = resultMsg
                }
                "set_volume" -> {
                    val pct = workflow.actionParam.filter { it.isDigit() }.toIntOrNull() ?: 60
                    systemControl.setMediaVolumePercent(pct)
                    _telemetry.value = systemControl.readTelemetry(currentBrightness)
                    _statusMessage.value = "Set media volume to $pct%"
                }
                "web_search" -> {
                    systemControl.searchWeb(workflow.actionParam.ifBlank { "AI technology news" })
                    _statusMessage.value = "Opened search for '${workflow.actionParam}'"
                }
                "whatsapp_draft" -> {
                    systemControl.sendWhatsAppMessage("", workflow.actionParam)
                    _statusMessage.value = "Opened WhatsApp draft."
                }
                "ai_briefing" -> {
                    _statusMessage.value = "Running AI Briefing..."
                    try {
                        val brief = geminiService.synthesizeResearch(
                            query = workflow.actionParam.ifBlank { "Daily productivity briefing" },
                            rawSnippets = "Device Battery: ${_telemetry.value.batteryPercent}%, Network: ${_telemetry.value.networkLabel}"
                        )
                        _fileAnalysis.value = UiState.Success(brief)
                        voiceEngine.speak(brief.take(500))
                        _statusMessage.value = "Briefing ready."
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _statusMessage.value = e.localizedMessage ?: "AI briefing failed."
                    }
                }
            }
        }
    }

    // --- Bluetooth HID Laptop Macro Recording & Infinite Repeat ---
    fun setMacroDefaultClickDelay(delayMs: Long) {
        pcHid?.setMacroDefaultClickDelay(delayMs)
    }

    fun setPendingMacroName(name: String) {
        pcHid?.setPendingMacroName(name)
    }

    fun addManualMacroStep(
        type: com.example.service.PcMacroStepType,
        arg: String = "",
        pressEnter: Boolean = false,
        dx: Int = 0,
        dy: Int = 0
    ) {
        pcHid?.addManualMacroStep(type, arg, pressEnter, dx, dy)
    }

    fun addStepToSavedMacro(
        macroId: String,
        type: com.example.service.PcMacroStepType,
        arg: String = "",
        pressEnter: Boolean = false
    ) {
        pcHid?.addStepToSavedMacro(macroId, type, arg, pressEnter)
    }

    fun reconnectLastLaptop() {
        val hid = pcHid ?: return
        _statusMessage.value = hid.tryReconnectLastHost()
    }

    fun startMacroRecording() {
        val hid = pcHid ?: return
        _statusMessage.value = hid.startMacroRecording()
    }

    fun stopAndSaveMacroRecording(name: String = "", overrideDelayMs: Long? = null): Boolean {
        val hid = pcHid ?: return false
        val saved = hid.stopAndSaveMacroRecording(name, overrideDelayMs)
        _statusMessage.value = hid.macroState.value.statusText
        return saved != null
    }

    fun cancelMacroRecording() {
        val hid = pcHid ?: return
        hid.cancelMacroRecording()
        _statusMessage.value = hid.macroState.value.statusText
    }

    fun runMacroOnce(macroId: String) {
        val hid = pcHid ?: return
        _statusMessage.value = hid.runMacroOnce(macroId)
    }

    fun startMacroRepeatLoop(macroId: String) {
        val hid = pcHid ?: return
        _statusMessage.value = hid.startRepeatMacro(macroId)
    }

    fun stopMacroRepeatLoop() {
        val hid = pcHid ?: return
        hid.stopRepeatMacro()
        _statusMessage.value = hid.macroState.value.statusText
    }

    fun updateMacroUniformClickDelay(macroId: String, delayMs: Long) {
        val hid = pcHid ?: return
        hid.updateMacroUniformClickDelay(macroId, delayMs)
        _statusMessage.value = hid.macroState.value.statusText
    }

    fun updateMacroStepDelay(macroId: String, stepId: String, delayMs: Long) {
        pcHid?.updateMacroStepDelay(macroId, stepId, delayMs)
    }

    fun removeMacroStep(macroId: String, stepId: String) {
        pcHid?.removeMacroStep(macroId, stepId)
    }

    fun deleteMacro(macroId: String) {
        pcHid?.deleteMacro(macroId)
        _statusMessage.value = "Deleted laptop macro workflow."
    }

    fun addWorkflowToChain(macroId: String, delayAfterMs: Long = 2000L) {
        val hid = pcHid ?: return
        _statusMessage.value = hid.addWorkflowToChain(macroId, delayAfterMs)
    }

    fun fillChainWithAllWorkflows(delayAfterMs: Long = 2000L) {
        val hid = pcHid ?: return
        _statusMessage.value = hid.fillChainWithAllWorkflows(delayAfterMs)
    }

    fun moveChainItem(index: Int, delta: Int) {
        pcHid?.moveChainItem(index, delta)
    }

    fun updateChainItemDelay(entryId: String, delayAfterMs: Long) {
        pcHid?.updateChainItemDelay(entryId, delayAfterMs)
    }

    fun removeChainItem(entryId: String) {
        pcHid?.removeChainItem(entryId)
    }

    fun clearMacroChain() {
        pcHid?.clearMacroChain()
        _statusMessage.value = "Cleared workflow sequence."
    }

    fun runMacroChainOnce() {
        val hid = pcHid ?: return
        _statusMessage.value = hid.runMacroChainOnce()
    }

    fun startRepeatMacroChain() {
        val hid = pcHid ?: return
        _statusMessage.value = hid.startRepeatMacroChain()
    }

    // --- Workspace Files ---
    fun openFolder(relPath: String) {
        _currentFolder.value = relPath
        refreshFiles()
    }

    fun navigateUpFolder() {
        val current = _currentFolder.value
        if (current.isBlank()) return
        val parent = current.substringBeforeLast("/", "")
        _currentFolder.value = if (parent == current) "" else parent
        refreshFiles()
    }

    fun refreshFiles() {
        val folder = _currentFolder.value
        viewModelScope.launch(Dispatchers.IO) {
            _workspaceFiles.value = systemControl.listWorkspaceFiles(folder)
        }
    }

    fun searchFiles(query: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _workspaceFiles.value = systemControl.searchWorkspaceFiles(query)
        }
    }

    fun createFile(name: String, content: String) {
        val folder = _currentFolder.value
        viewModelScope.launch(Dispatchers.IO) {
            if (systemControl.createWorkspaceFile(folder, name, content)) {
                _workspaceFiles.value = systemControl.listWorkspaceFiles(folder)
                _statusMessage.value = "Created '$name'."
            } else {
                _statusMessage.value = "Invalid file name."
            }
        }
    }

    fun createFolder(name: String) {
        val folder = _currentFolder.value
        viewModelScope.launch(Dispatchers.IO) {
            if (systemControl.createWorkspaceFolder(folder, name)) {
                _workspaceFiles.value = systemControl.listWorkspaceFiles(folder)
                _statusMessage.value = "Created folder '$name'."
            } else {
                _statusMessage.value = "Could not create folder."
            }
        }
    }

    fun renameFile(relPath: String, newName: String) {
        val folder = _currentFolder.value
        viewModelScope.launch(Dispatchers.IO) {
            if (systemControl.renameWorkspaceFile(relPath, newName)) {
                _workspaceFiles.value = systemControl.listWorkspaceFiles(folder)
                _statusMessage.value = "Renamed to '$newName'."
            } else {
                _statusMessage.value = "Rename failed."
            }
        }
    }

    fun listWorkspaceFolders(): List<String> = systemControl.listWorkspaceFolders()

    fun moveFile(relPath: String, targetFolder: String) {
        val folder = _currentFolder.value
        viewModelScope.launch(Dispatchers.IO) {
            if (systemControl.moveWorkspaceFile(relPath, targetFolder)) {
                _workspaceFiles.value = systemControl.listWorkspaceFiles(folder)
                val label = targetFolder.ifBlank { "root" }
                _statusMessage.value = "Moved to '$label'."
            } else {
                _statusMessage.value = "Move failed."
            }
        }
    }

    fun moveFileToParent(relPath: String) {
        val parentFolder = _currentFolder.value.substringBeforeLast("/", "")
        moveFile(relPath, parentFolder)
    }

    fun deleteFile(relPath: String) {
        val folder = _currentFolder.value
        viewModelScope.launch(Dispatchers.IO) {
            if (systemControl.deleteWorkspaceFile(relPath)) {
                _workspaceFiles.value = systemControl.listWorkspaceFiles(folder)
                _statusMessage.value = "Deleted."
            }
        }
    }

    fun readFileText(relPath: String): String = systemControl.readWorkspaceFileText(relPath)

    fun analyzeWorkspaceFile(file: WorkspaceFile) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                systemControl.readWorkspaceFileText(file.relativePath)
            }
            if (text.isBlank()) {
                _statusMessage.value = "File is empty or unreadable as text."
                return@launch
            }
            _fileAnalysis.value = UiState.Loading
            try {
                val res = geminiService.analyzeFileContent(file.name, text)
                _fileAnalysis.value = UiState.Success(res)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _fileAnalysis.value = UiState.Error(e.localizedMessage ?: "File analysis failed.")
            }
        }
    }

    fun dismissFileAnalysis() {
        _fileAnalysis.value = null
    }

    // --- Communication & Contacts ---
    fun loadContacts() {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) {
                systemControl.readDeviceContacts()
            }
            _contacts.value = list
            _statusMessage.value = "Loaded ${list.size} contacts."
        }
    }

    fun sendWhatsApp(phone: String, message: String) {
        val ok = systemControl.sendWhatsAppMessage(phone, message)
        _statusMessage.value = if (ok) "Launching WhatsApp..." else "Unable to launch WhatsApp."
    }

    fun dialContact(phone: String) {
        systemControl.dialPhone(phone)
    }

    fun generateSmartReplies(incomingMessage: String, contextNote: String) {
        if (incomingMessage.isBlank()) return
        viewModelScope.launch {
            _smartReplies.value = UiState.Loading
            try {
                val set = geminiService.generateSmartReplies(incomingMessage, contextNote)
                _smartReplies.value = UiState.Success(set)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _smartReplies.value = UiState.Error(e.localizedMessage ?: "Failed to generate smart replies.")
            }
        }
    }

    private companion object {
        const val TAG = "ControlAutoVM"
    }
}
