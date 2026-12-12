package com.example.service

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.core.VoiceGender
import com.example.core.enforceFemalePreset
import com.example.core.resolveVoicePreset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.roundToInt

enum class VoiceStatus {
    IDLE,
    LISTENING,
    WAKE_STANDBY,
    SPEAKING,
    ERROR
}

data class VoiceLanguageOption(
    val label: String,
    val tag: String
)

val SUPPORTED_VOICE_LANGUAGES = listOf(
    VoiceLanguageOption("Bengali (Bangladesh)", "bn-BD"),
    VoiceLanguageOption("English (US)", "en-US"),
    VoiceLanguageOption("Hindi", "hi-IN"),
    VoiceLanguageOption("Arabic", "ar-SA"),
    VoiceLanguageOption("Spanish", "es-ES"),
    VoiceLanguageOption("French", "fr-FR"),
    VoiceLanguageOption("German", "de-DE"),
    VoiceLanguageOption("Japanese", "ja-JP")
)

class VoiceEngine(private val context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val voiceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var speechRecognizer: SpeechRecognizer? = null
    private var usingOnDeviceFallback = false
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private val _status = MutableStateFlow(VoiceStatus.IDLE)
    val status: StateFlow<VoiceStatus> = _status.asStateFlow()

    private val _isSessionActive = MutableStateFlow(false)
    val isSessionActive: StateFlow<Boolean> = _isSessionActive.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _isMicListeningNow = MutableStateFlow(false)
    val isMicListeningNow: StateFlow<Boolean> = _isMicListeningNow.asStateFlow()

    private val _isUserSpeaking = MutableStateFlow(false)
    val isUserSpeaking: StateFlow<Boolean> = _isUserSpeaking.asStateFlow()

    private val _isTranscribing = MutableStateFlow(false)
    val isTranscribing: StateFlow<Boolean> = _isTranscribing.asStateFlow()

    private val _isSynthesizingSpeech = MutableStateFlow(false)
    val isSynthesizingSpeech: StateFlow<Boolean> = _isSynthesizingSpeech.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    @Volatile
    private var currentLanguageTag = "bn-BD"
    private var activeLanguageOverride: String? = null
    private var currentSpeechRate = 1.0f
    @Volatile
    private var currentVoicePreset = "Aoede - Breezy"
    private var currentAssistantName = "MYRA"
    @Volatile
    private var currentVolumeGain = 1.0f

    @Volatile
    private var cloudTtsCooldownUntilMs = 0L
    @Volatile
    private var consecutiveCloudTtsFailures = 0
    @Volatile
    private var lastKnownLocalVoicesCount = 0
    @Volatile
    private var localLockedGenerationId = -1L
    private val localVoiceCacheLock = Any()
    private val lockedLocalVoiceNames = mutableMapOf<String, String>()

    @Volatile
    private var forceOfflineMode = false
    @Volatile
    private var bengaliOnlyLocked = true
    @Volatile
    private var femaleVoiceLocked = true
    @Volatile
    private var wakeModeActive = false
    @Volatile
    private var continuousModeActive = false
    @Volatile
    private var isRecognizerListening = false
    @Volatile
    private var isAiSpeaking = false
    @Volatile
    private var speechStartedAtMs = 0L
    @Volatile
    private var lastAiSpeechEndedAtMs = 0L
    @Volatile
    private var lastBargeInAtMs = 0L
    @Volatile
    private var recentSpokenNormalized = ""
    private var activeUtteranceCount = 0
    private var serverDisconnectRetries = 0
    private var consecutiveNoMatchCount = 0
    @Volatile
    private var consecutiveSttFailures = 0

    private var onFinalResultCallback: ((String) -> Unit)? = null
    private var onBargeInCallback: (() -> Unit)? = null
    private var audioTranscriber: (suspend (ByteArray) -> String?)? = null
    private var voiceAudioTurnHandler: (suspend (ByteArray, Boolean) -> Boolean)? = null
    private var cloudTtsSynthesizer: (suspend (String, String) -> ByteArray?)? = null
    private var pendingRestartRunnable: Runnable? = null
    private var transcribeJob: Job? = null

    private data class CloudTtsItem(
        val generationId: Long,
        val text: String,
        val voicePreset: String,
        val pcmDeferred: Deferred<ByteArray?>
    )

    private val ttsQueueLock = Any()
    private var ttsGenerationId = 0L
    private val cloudTtsQueue = ArrayDeque<CloudTtsItem>()
    private var cloudConsumerJob: Job? = null
    @Volatile
    private var activeAudioTrack: AudioTrack? = null

    private val vadLoopActive = AtomicBoolean(false)
    private var vadLoopThread: Thread? = null

    init {
        initTts()
        MyraVoiceService.onStopRequested = {
            stopListening()
        }
        MyraVoiceService.onToggleMuteRequested = {
            toggleMute()
        }
        MyraVoiceService.onInterruptRequested = {
            interruptSpeakingForUser(notifyListener = true)
            if (_isMuted.value) {
                setMuted(false)
            } else {
                resumeListeningIfSessionActive()
            }
        }
    }

    fun setOnBargeInListener(listener: (() -> Unit)?) {
        onBargeInCallback = listener
    }

    fun setAudioTranscriber(transcriber: (suspend (ByteArray) -> String?)?) {
        audioTranscriber = transcriber
    }

    fun setVoiceAudioTurnHandler(handler: (suspend (ByteArray, Boolean) -> Boolean)?) {
        voiceAudioTurnHandler = handler
    }

    fun setCloudTtsSynthesizer(synthesizer: (suspend (String, String) -> ByteArray?)?) {
        cloudTtsSynthesizer = synthesizer
    }

    private fun initTts() {
        tts = TextToSpeech(appContext) { result ->
            if (result == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                applyLanguageAndRate(Locale.forLanguageTag(currentLanguageTag))
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post {
                            isAiSpeaking = true
                            speechStartedAtMs = System.currentTimeMillis()
                            _status.value = VoiceStatus.SPEAKING
                            _rmsLevel.value = 0.65f
                            if (_isSessionActive.value) {
                                MyraVoiceService.startOrUpdate(
                                    appContext,
                                    "কথা বলছি ও শুনছি...",
                                    isMuted = _isMuted.value
                                )
                                ensureListeningDuringSpeech()
                            }
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        mainHandler.post {
                            activeUtteranceCount = (activeUtteranceCount - 1).coerceAtLeast(0)
                            if (activeUtteranceCount == 0) {
                                onSpeechCycleComplete()
                            }
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post {
                            activeUtteranceCount = (activeUtteranceCount - 1).coerceAtLeast(0)
                            if (activeUtteranceCount == 0) {
                                onSpeechCycleComplete()
                            }
                        }
                    }
                })
            }
        }
    }

    private fun onSpeechCycleComplete() {
        mainHandler.post {
            isAiSpeaking = false
            activeUtteranceCount = 0
            lastAiSpeechEndedAtMs = System.currentTimeMillis()
            _rmsLevel.value = 0f
            if (continuousModeActive || wakeModeActive) {
                _status.value = if (wakeModeActive) VoiceStatus.WAKE_STANDBY else VoiceStatus.LISTENING
                if (!_isMuted.value) {
                    if (_isSessionActive.value) {
                        MyraVoiceService.startOrUpdate(
                            appContext,
                            "আমি শুনছি...",
                            isMuted = _isMuted.value
                        )
                    }
                    // If continuous AudioRecord VAD is active, it NEVER stops or restarts -> 0 beeps!
                    if (!vadLoopActive.get()) {
                        resumeListeningEngineIfNeeded(delayMs = 110L)
                    }
                }
            } else {
                _status.value = VoiceStatus.IDLE
            }
        }
    }

    fun updateSettings(
        languageTag: String,
        speechRate: Float,
        voicePreset: String = currentVoicePreset,
        assistantName: String = currentAssistantName,
        forceOffline: Boolean = forceOfflineMode,
        volumePercent: Int = (currentVolumeGain * 100f).toInt(),
        bengaliOnlyLock: Boolean = bengaliOnlyLocked,
        femaleVoiceLock: Boolean = femaleVoiceLocked
    ) {
        bengaliOnlyLocked = bengaliOnlyLock
        femaleVoiceLocked = femaleVoiceLock
        val rawTag = languageTag.ifBlank { "bn-BD" }
        val nextTag = if (bengaliOnlyLock && !rawTag.startsWith("bn", ignoreCase = true)) {
            "bn-BD"
        } else {
            rawTag
        }
        val langChanged = nextTag != currentLanguageTag
        if (langChanged) {
            activeLanguageOverride = null
        }
        val rawPreset = voicePreset.trim().ifBlank { currentVoicePreset }
        val cleanPreset = enforceFemalePreset(rawPreset, femaleVoiceLock)
        val presetChanged = !cleanPreset.equals(currentVoicePreset, ignoreCase = true)
        val rateChanged = abs(speechRate - currentSpeechRate) > 0.01f
        currentLanguageTag = nextTag
        currentSpeechRate = speechRate
        currentVoicePreset = cleanPreset
        currentAssistantName = assistantName.ifBlank { "MYRA" }
        forceOfflineMode = forceOffline
        currentVolumeGain = (volumePercent.coerceIn(10, 100) / 100f)
        if (presetChanged) {
            cloudTtsCooldownUntilMs = 0L
            consecutiveCloudTtsFailures = 0
        }
        if ((langChanged || presetChanged || rateChanged) && !isAiSpeaking) {
            mainHandler.post {
                applyLanguageAndRate(Locale.forLanguageTag(currentLanguageTag))
            }
        }
    }

    fun updateVoicePresetImmediate(preset: String) {
        val effective = enforceFemalePreset(preset, femaleVoiceLocked)
        val resolved = resolveVoicePreset(effective)
        currentVoicePreset = resolved.id
        cloudTtsCooldownUntilMs = 0L
        consecutiveCloudTtsFailures = 0
        mainHandler.post {
            applyLanguageAndRate(Locale.forLanguageTag(currentLanguageTag), resolved.id)
        }
    }

    fun getLockedVoicePreset(): String = enforceFemalePreset(currentVoicePreset, femaleVoiceLocked)

    fun isSpeakingNow(): Boolean = isAiSpeaking

    /**
     * Unified female-locked speaker for background services (Notifications, Floating Bubble,
     * Bluetooth Peer, Wi-Fi Peer) so switching apps NEVER switches voice gender to male.
     */
    fun speakBackgroundNotice(text: String) {
        val clean = sanitizeForNaturalSpeech(text).take(600)
        if (clean.isBlank()) return
        val lockedPreset = getLockedVoicePreset()
        speakQueued(
            text = clean,
            flush = true,
            voicePresetOverride = lockedPreset,
            isPreview = false,
            preferFastLocal = false
        )
    }

    private fun hasAvailableVoiceForLanguage(languagePrefix: String): Boolean {
        if (!ttsReady) return false
        val voices = try {
            tts?.voices?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        if (voices.any { v ->
                v.locale?.language.equals(languagePrefix, ignoreCase = true) && isVoiceInstalled(v)
            }) {
            return true
        }
        if (languagePrefix.equals("bn", ignoreCase = true)) {
            val bdAvail = try { tts?.isLanguageAvailable(Locale.forLanguageTag("bn-BD")) ?: TextToSpeech.LANG_NOT_SUPPORTED } catch (_: Exception) { TextToSpeech.LANG_NOT_SUPPORTED }
            val inAvail = try { tts?.isLanguageAvailable(Locale.forLanguageTag("bn-IN")) ?: TextToSpeech.LANG_NOT_SUPPORTED } catch (_: Exception) { TextToSpeech.LANG_NOT_SUPPORTED }
            return bdAvail != TextToSpeech.LANG_NOT_SUPPORTED || inAvail != TextToSpeech.LANG_NOT_SUPPORTED
        }
        val checkLocale = Locale.forLanguageTag(currentLanguageTag)
        val avail = try {
            tts?.isLanguageAvailable(checkLocale) ?: TextToSpeech.LANG_NOT_SUPPORTED
        } catch (_: Exception) {
            TextToSpeech.LANG_NOT_SUPPORTED
        }
        return avail >= TextToSpeech.LANG_AVAILABLE
    }

    fun clearError() {
        _errorMessage.value = null
    }

    fun publishRecognizedTranscript(text: String) {
        val clean = text.trim()
        if (clean.isNotBlank()) {
            mainHandler.post {
                _partialTranscript.value = clean
            }
        }
    }

    fun toggleMute() {
        setMuted(!_isMuted.value)
    }

    fun setMuted(muted: Boolean) {
        _isMuted.value = muted
        mainHandler.post {
            if (muted) {
                cancelPendingRestart()
                stopVadLoop()
                cancelCurrentRecognizerOnly()
                _isMicListeningNow.value = false
                _isUserSpeaking.value = false
                if (_isSessionActive.value) {
                    MyraVoiceService.startOrUpdate(appContext, "মাইক্রোফোন মিউট করা আছে", isMuted = true)
                }
            } else if (_isSessionActive.value && (continuousModeActive || wakeModeActive)) {
                _status.value = when {
                    isAiSpeaking -> VoiceStatus.SPEAKING
                    wakeModeActive -> VoiceStatus.WAKE_STANDBY
                    else -> VoiceStatus.LISTENING
                }
                MyraVoiceService.startOrUpdate(
                    appContext,
                    if (isAiSpeaking) "কথা বলছি ও শুনছি..." else "আমি শুনছি...",
                    isMuted = false
                )
                resumeListeningEngineIfNeeded(delayMs = 0L)
            }
        }
    }

    private fun isFemalePresetActive(preset: String = currentVoicePreset): Boolean {
        return femaleVoiceLocked || resolveVoicePreset(preset).gender == VoiceGender.FEMALE
    }

    private fun hasExplicitGenderMatchedLocalVoice(languagePrefix: String, preferFemale: Boolean): Boolean {
        if (!ttsReady) return false
        val voices = try {
            tts?.voices?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        return voices.any { v ->
            v.locale?.language.equals(languagePrefix, ignoreCase = true) &&
                isVoiceInstalled(v) &&
                !v.isNetworkConnectionRequired &&
                if (preferFemale) hasExplicitFemaleTag(v) else hasExplicitMaleTag(v)
        }
    }

    private fun hasExplicitFemaleTag(voice: Voice): Boolean {
        val name = voice.name.lowercase(Locale.ROOT)
        val featuresJoined = voice.features?.joinToString(" ")?.lowercase(Locale.ROOT).orEmpty()
        if (featuresJoined.contains("gender=female") || featuresJoined.contains("female")) return true
        if (featuresJoined.contains("gender=male")) return false
        val femaleTokens = listOf(
            "female", "#female", "-f-", "-ban-", "x-ban", "bnf", "x-bnf", "bnx", "x-bnx",
            "bdf", "x-bdf", "bdc", "x-bdc", "abd", "bna", "x-bna", "bac", "x-bac", "ahp",
            "bn-bd-x-ban", "bn-bd-x-bdf", "bn-bd-x-bdc", "bn-in-x-bnf", "bn-in-x-bnx", "bn-in-x-bna",
            "bn-in-x-ahp", "bn-bd-x-ahp", "bn-bd-x-bac",
            "sfb", "sfg", "iob", "iog", "tpf", "kpf", "wavenet-a", "wavenet-c",
            "wavenet-e", "wavenet-f", "neural2-a", "neural2-c", "neural2-e", "neural2-f",
            "standard-a", "standard-c"
        )
        return femaleTokens.any { name.contains(it) || featuresJoined.contains(it) }
    }

    private fun hasExplicitMaleTag(voice: Voice): Boolean {
        val name = voice.name.lowercase(Locale.ROOT)
        val featuresJoined = voice.features?.joinToString(" ")?.lowercase(Locale.ROOT).orEmpty()
        if (featuresJoined.contains("gender=male")) return true
        if (hasExplicitFemaleTag(voice)) return false
        val maleTokens = listOf(
            "#male", "male_", "_male", "-m-", "-bdb-", "x-bdb", "-bdd-", "x-bdd",
            "-bde-", "x-bde", "-end-", "x-end", "-bnm-", "x-bnm", "-bin-", "x-bin",
            "bn-bd-x-bdb", "bn-bd-x-bdd", "bn-bd-x-bde", "bn-bd-x-end",
            "bn-in-x-bin", "bn-in-x-bnm", "bn-in-x-end",
            "-iom-", "-iol-", "-tpd-", "wavenet-b", "wavenet-d", "neural2-b", "neural2-d",
            "standard-b", "standard-d"
        )
        return maleTokens.any { name.contains(it) || featuresJoined.contains(it) } ||
            Regex("(^|[^a-z])male([^a-z]|$)").containsMatchIn("$name $featuresJoined")
    }

    private fun isVoiceInstalled(voice: Voice): Boolean {
        val features = voice.features ?: return true
        return features.none {
            it.equals("notInstalled", ignoreCase = true) ||
                it.equals(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED, ignoreCase = true)
        }
    }

    private fun scoreVoiceCandidate(
        voice: Voice,
        targetLocale: Locale,
        preferFemale: Boolean,
        requireInstalled: Boolean = true,
        requireOffline: Boolean = false,
        requireExplicitGender: Boolean = false,
        allowOppositeGender: Boolean = false
    ): Int {
        val vLocale = voice.locale ?: return Int.MIN_VALUE
        if (!vLocale.language.equals(targetLocale.language, ignoreCase = true)) {
            return Int.MIN_VALUE
        }
        val installed = isVoiceInstalled(voice)
        if (requireInstalled && !installed) {
            return Int.MIN_VALUE
        }
        if (requireOffline && voice.isNetworkConnectionRequired) {
            return Int.MIN_VALUE
        }

        val isFemale = hasExplicitFemaleTag(voice)
        val isMale = hasExplicitMaleTag(voice)

        if (requireExplicitGender) {
            if (preferFemale && !isFemale) return Int.MIN_VALUE
            if (!preferFemale && !isMale) return Int.MIN_VALUE
        }

        if (preferFemale && isMale && !allowOppositeGender) return Int.MIN_VALUE
        if (!preferFemale && isFemale && !allowOppositeGender) return Int.MIN_VALUE

        var score = 0
        if (preferFemale) {
            if (isFemale) score += 2500
            if (isMale) score -= 5000
        } else {
            if (isMale) score += 2500
            if (isFemale) score -= 5000
        }

        if (!voice.isNetworkConnectionRequired) {
            score += 1200
        }
        if (installed) {
            score += 400
        }
        if (vLocale.country.equals(targetLocale.country, ignoreCase = true)) {
            score += 20
        }
        if (voice.quality >= Voice.QUALITY_HIGH) {
            score += 10
        }
        return score
    }

    private fun applyLanguageAndRate(targetLocale: Locale, overridePreset: String? = null) {
        if (!ttsReady) return
        val engine = tts ?: return
        val rawPreset = overridePreset ?: currentVoicePreset
        val effectivePresetId = enforceFemalePreset(rawPreset, femaleVoiceLocked)
        val resolvedPreset = resolveVoicePreset(effectivePresetId)
        val preferFemale = femaleVoiceLocked || resolvedPreset.gender == VoiceGender.FEMALE
        val cacheKey = "${targetLocale.language.lowercase(Locale.ROOT)}:${if (preferFemale) VoiceGender.FEMALE.name else resolvedPreset.gender.name}"

        val voices = try {
            engine.voices?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        if (voices.size > lastKnownLocalVoicesCount) {
            synchronized(localVoiceCacheLock) {
                lockedLocalVoiceNames.clear()
            }
            lastKnownLocalVoicesCount = voices.size
        }

        val cachedVoiceName = synchronized(localVoiceCacheLock) { lockedLocalVoiceNames[cacheKey] }
        val cachedVoice = cachedVoiceName?.let { cached ->
            voices.firstOrNull {
                it.name == cached &&
                    isVoiceInstalled(it) &&
                    it.locale?.language.equals(targetLocale.language, ignoreCase = true) &&
                    (!preferFemale || !hasExplicitMaleTag(it))
            }
        }

        fun pickBestVoice(
            requireInstalled: Boolean,
            requireOffline: Boolean,
            requireExplicitGender: Boolean,
            allowOppositeGender: Boolean
        ): Pair<Voice, Int>? = voices
            .mapNotNull { v ->
                val s = scoreVoiceCandidate(
                    voice = v,
                    targetLocale = targetLocale,
                    preferFemale = preferFemale,
                    requireInstalled = requireInstalled,
                    requireOffline = requireOffline,
                    requireExplicitGender = requireExplicitGender,
                    allowOppositeGender = allowOppositeGender
                )
                if (s == Int.MIN_VALUE) null else v to s
            }
            .maxByOrNull { it.second }

        val selectedVoice: Pair<Voice, Int>? = if (cachedVoice != null) {
            cachedVoice to scoreVoiceCandidate(cachedVoice, targetLocale, preferFemale, requireInstalled = true)
        } else {
            pickBestVoice(requireInstalled = true, requireOffline = true, requireExplicitGender = true, allowOppositeGender = false)
                ?: pickBestVoice(requireInstalled = true, requireOffline = false, requireExplicitGender = true, allowOppositeGender = false)
                ?: pickBestVoice(requireInstalled = true, requireOffline = true, requireExplicitGender = false, allowOppositeGender = false)
                ?: pickBestVoice(requireInstalled = true, requireOffline = false, requireExplicitGender = false, allowOppositeGender = false)
                ?: pickBestVoice(requireInstalled = true, requireOffline = true, requireExplicitGender = false, allowOppositeGender = true)
                ?: pickBestVoice(requireInstalled = true, requireOffline = false, requireExplicitGender = false, allowOppositeGender = true)
        }

        var matchedRequestedGender = false
        if (selectedVoice != null) {
            val (bestVoice, bestScore) = selectedVoice
            try {
                // Only set engine.voice (avoid calling engine.language which resets OEM TTS voice back to default)
                if (engine.voice?.name != bestVoice.name) {
                    engine.voice = bestVoice
                }
                matchedRequestedGender = if (preferFemale) {
                    hasExplicitFemaleTag(bestVoice)
                } else {
                    hasExplicitMaleTag(bestVoice)
                }
                if (voices.isNotEmpty() && matchedRequestedGender) {
                    synchronized(localVoiceCacheLock) {
                        lockedLocalVoiceNames[cacheKey] = bestVoice.name
                    }
                }
                Log.d(TAG, "Locked local TTS voice=${bestVoice.name} locale=${bestVoice.locale} net=${bestVoice.isNetworkConnectionRequired} score=$bestScore matchedGender=$matchedRequestedGender")
            } catch (_: Exception) {
                setFallbackLanguage(engine, targetLocale)
            }
        } else {
            setFallbackLanguage(engine, targetLocale)
        }

        val effectiveRate = if (targetLocale.language.equals("bn", ignoreCase = true)) {
            (currentSpeechRate * 0.98f).coerceIn(0.75f, 1.50f)
        } else {
            currentSpeechRate.coerceIn(0.75f, 1.55f)
        }
        engine.setSpeechRate(effectiveRate)
        val basePitch = resolvedPreset.localTtsPitch
        val finalPitch = when {
            preferFemale && !matchedRequestedGender -> (basePitch + 0.34f).coerceIn(1.40f, 1.50f)
            !preferFemale && !matchedRequestedGender -> (basePitch - 0.16f).coerceIn(0.70f, 0.80f)
            else -> basePitch
        }
        engine.setPitch(finalPitch)
    }

    private fun setFallbackLanguage(engine: TextToSpeech, targetLocale: Locale) {
        val res = engine.setLanguage(targetLocale)
        if ((res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) &&
            targetLocale.language == "bn"
        ) {
            val fallbackBn = Locale.forLanguageTag("bn-IN")
            val resIn = engine.setLanguage(fallbackBn)
            if ((resIn == TextToSpeech.LANG_MISSING_DATA || resIn == TextToSpeech.LANG_NOT_SUPPORTED) &&
                !bengaliOnlyLocked
            ) {
                engine.setLanguage(Locale.US)
            }
        }
    }

    fun speak(
        text: String,
        voicePresetOverride: String? = null,
        isPreview: Boolean = false,
        preferFastLocal: Boolean = false
    ) {
        speakQueued(
            text = text,
            flush = true,
            voicePresetOverride = voicePresetOverride,
            isPreview = isPreview,
            preferFastLocal = preferFastLocal
        )
    }

    fun speakQueued(
        text: String,
        flush: Boolean = false,
        voicePresetOverride: String? = null,
        isPreview: Boolean = false,
        preferFastLocal: Boolean = false
    ) {
        val cleaned = sanitizeForNaturalSpeech(text).take(1800)

        if (cleaned.isBlank()) {
            if (flush) resumeListeningIfSessionActive()
            return
        }

        val rawPreset = voicePresetOverride?.takeIf { it.isNotBlank() } ?: currentVoicePreset
        val presetToUse = enforceFemalePreset(rawPreset, femaleVoiceLocked)
        if (isPreview) {
            cloudTtsCooldownUntilMs = 0L
            consecutiveCloudTtsFailures = 0
        }
        if (shouldUseCloudTts(cleaned, isPreview, preferFastLocal, presetToUse)) {
            enqueueCloudTts(cleaned, flush, presetToUse)
            return
        }

        if (flush) {
            clearCloudTtsQueue()
        }
        val genSnapshot = synchronized(ttsQueueLock) { ttsGenerationId }
        speakViaLocalAndroidTts(
            cleaned = cleaned,
            flush = flush,
            voicePresetOverride = presetToUse,
            expectedGenerationId = genSnapshot
        )
    }

    private fun shouldUseCloudTts(
        cleanedText: String,
        isPreview: Boolean = false,
        preferFastLocal: Boolean = false,
        presetToUse: String = currentVoicePreset
    ): Boolean {
        val cooldownCleared = isPreview || System.currentTimeMillis() >= cloudTtsCooldownUntilMs
        val cloudReady = cloudTtsSynthesizer != null && !forceOfflineMode && isNetworkConnected() && cooldownCleared
        if (!cloudReady) return false

        val preferFemale = femaleVoiceLocked || resolveVoicePreset(presetToUse).gender == VoiceGender.FEMALE
        val hasBengali = cleanedText.any { it in '\u0980'..'\u09FF' }
        val langPrefix = if (hasBengali || bengaliOnlyLocked || currentLanguageTag.startsWith("bn", ignoreCase = true)) {
            "bn"
        } else {
            currentLanguageTag.substringBefore("-").ifBlank { "en" }
        }
        val hasMatchedLocalVoice = hasExplicitGenderMatchedLocalVoice(langPrefix, preferFemale)

        // If device TTS only has a Male voice for Bengali (common OEM issue), ALWAYS use Cloud Female Neural TTS!
        if (preferFemale && !hasMatchedLocalVoice) {
            return true
        }
        if (preferFastLocal) return false
        // When a genuine local female voice IS installed, use it for <120ms ultra-low latency
        if (!isPreview && langPrefix == "bn" && hasMatchedLocalVoice) {
            return false
        }
        return true
    }

    private fun enqueueCloudTts(cleaned: String, flush: Boolean, voicePresetToUse: String) {
        val synth = cloudTtsSynthesizer ?: run {
            val genSnapshot = synchronized(ttsQueueLock) { ttsGenerationId }
            speakViaLocalAndroidTts(cleaned, flush, voicePresetToUse, genSnapshot)
            return
        }
        val oldJobToCancel: Job?
        synchronized(ttsQueueLock) {
            if (flush) {
                ttsGenerationId++
                localLockedGenerationId = -1L
                cloudTtsQueue.forEach { it.pcmDeferred.cancel() }
                cloudTtsQueue.clear()
                oldJobToCancel = cloudConsumerJob
                cloudConsumerJob = null
                stopCloudAudioTrackOnly()
                mainHandler.post {
                    try {
                        tts?.stop()
                    } catch (_: Exception) {
                    }
                }
                activeUtteranceCount = 0
                recentSpokenNormalized = cleaned.lowercase(Locale.ROOT)
            } else {
                oldJobToCancel = null
                if (localLockedGenerationId == ttsGenerationId) {
                    // Stay locked on Local Android TTS for the remainder of this multi-sentence reply
                    speakViaLocalAndroidTts(
                        cleaned = cleaned,
                        flush = false,
                        voicePresetOverride = voicePresetToUse,
                        expectedGenerationId = ttsGenerationId
                    )
                    return
                }
                recentSpokenNormalized = (recentSpokenNormalized + " " + cleaned.lowercase(Locale.ROOT)).takeLast(600)
            }
            val gen = ttsGenerationId
            val deferred = voiceScope.async {
                try {
                    synth(cleaned, voicePresetToUse)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
            cloudTtsQueue.addLast(CloudTtsItem(gen, cleaned, voicePresetToUse, deferred))
            _isSynthesizingSpeech.value = true

            if (cloudConsumerJob?.isActive != true) {
                cloudConsumerJob = voiceScope.launch {
                    consumeCloudTtsQueue()
                }
            }
        }
        oldJobToCancel?.cancel()
    }

    private suspend fun consumeCloudTtsQueue() {
        var fellBackToLocalTts = false
        var localFallbackFlushed = false
        while (voiceScope.isActive) {
            val nextItem = synchronized(ttsQueueLock) {
                if (cloudTtsQueue.isEmpty()) null else cloudTtsQueue.removeFirst()
            } ?: break

            val currentGenAtPop = synchronized(ttsQueueLock) { ttsGenerationId }
            if (nextItem.generationId != currentGenAtPop) continue

            if (fellBackToLocalTts || localLockedGenerationId == nextItem.generationId) {
                nextItem.pcmDeferred.cancel()
                val shouldFlush = !localFallbackFlushed
                localFallbackFlushed = true
                speakViaLocalAndroidTts(
                    cleaned = nextItem.text,
                    flush = shouldFlush,
                    voicePresetOverride = nextItem.voicePreset,
                    expectedGenerationId = nextItem.generationId
                )
                continue
            }

            val pcmBytes = try {
                nextItem.pcmDeferred.await()
            } catch (_: CancellationException) {
                continue
            } catch (_: Exception) {
                null
            }

            val stillValid = synchronized(ttsQueueLock) { nextItem.generationId == ttsGenerationId }
            if (!stillValid) continue

            if (pcmBytes != null && pcmBytes.isNotEmpty()) {
                consecutiveCloudTtsFailures = 0
                cloudTtsCooldownUntilMs = 0L
                _isSynthesizingSpeech.value = false
                playCloudPcmBlocking(pcmBytes, nextItem.generationId)
            } else {
                consecutiveCloudTtsFailures++
                if (consecutiveCloudTtsFailures >= 2) {
                    cloudTtsCooldownUntilMs = System.currentTimeMillis() + 45_000L
                }
                localLockedGenerationId = nextItem.generationId
                _isSynthesizingSpeech.value = false
                fellBackToLocalTts = true
                val shouldFlush = !localFallbackFlushed
                localFallbackFlushed = true
                speakViaLocalAndroidTts(
                    cleaned = nextItem.text,
                    flush = shouldFlush,
                    voicePresetOverride = nextItem.voicePreset,
                    expectedGenerationId = nextItem.generationId
                )
            }
        }

        _isSynthesizingSpeech.value = false
        val moreQueued = synchronized(ttsQueueLock) { cloudTtsQueue.isNotEmpty() }
        if (!fellBackToLocalTts && !moreQueued && activeUtteranceCount == 0 && isAiSpeaking) {
            onSpeechCycleComplete()
        }
    }

    private fun prepareClearSpeechPcm(rawPcm: ByteArray): ByteArray {
        val usableLen = rawPcm.size - (rawPcm.size % 2)
        if (usableLen < 4) return rawPcm

        val sampleCount = usableLen / 2
        val samples = ShortArray(sampleCount)
        var maxPeak = 0
        for (i in 0 until sampleCount) {
            val lo = rawPcm[i * 2].toInt() and 0xFF
            val hi = rawPcm[i * 2 + 1].toInt()
            val sample = ((hi shl 8) or lo).toShort()
            samples[i] = sample
            val mag = abs(sample.toInt())
            if (mag > maxPeak) maxPeak = mag
        }

        // Normalize quiet or overly hot peaks for crisp, distortion-free speech
        val gain = when {
            maxPeak in 800..15000 -> (24500f / maxPeak.toFloat()).coerceAtMost(2.3f)
            maxPeak > 30500 -> 28500f / maxPeak.toFloat()
            else -> 1.0f
        }
        val fadeSamples = minOf(240, sampleCount / 6) // 10ms @ 24kHz fade-in/out eliminates pops

        val out = ByteArray(usableLen)
        for (i in 0 until sampleCount) {
            var env = 1.0f
            if (fadeSamples > 0) {
                if (i < fadeSamples) {
                    env = i.toFloat() / fadeSamples.toFloat()
                } else if (i >= sampleCount - fadeSamples) {
                    env = (sampleCount - 1 - i).toFloat() / fadeSamples.toFloat()
                }
            }
            val scaled = (samples[i] * gain * env).toInt().coerceIn(-32767, 32767)
            out[i * 2] = (scaled and 0xFF).toByte()
            out[i * 2 + 1] = ((scaled shr 8) and 0xFF).toByte()
        }
        return out
    }

    private suspend fun playCloudPcmBlocking(pcmBytes: ByteArray, itemGen: Long) {
        val sampleRate = 24000
        val processedPcm = prepareClearSpeechPcm(pcmBytes)
        val totalFrames = processedPcm.size / 2
        if (totalFrames <= 0) return

        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return

        var track: AudioTrack? = null
        try {
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBuf * 2, 16384))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            if (track.state != AudioTrack.STATE_INITIALIZED) {
                track.release()
                return
            }

            val validNow = synchronized(ttsQueueLock) { itemGen == ttsGenerationId }
            if (!validNow) {
                track.release()
                return
            }

            track.setVolume(currentVolumeGain)
            activeAudioTrack = track
            isAiSpeaking = true
            speechStartedAtMs = System.currentTimeMillis()
            mainHandler.post {
                _partialTranscript.value = ""
                _status.value = VoiceStatus.SPEAKING
                _rmsLevel.value = 0.68f
                if (_isSessionActive.value) {
                    MyraVoiceService.startOrUpdate(
                        appContext,
                        "কথা বলছি ও শুনছি...",
                        isMuted = _isMuted.value
                    )
                    ensureListeningDuringSpeech()
                }
            }

            track.play()
            val chunkBytes = 4096
            var offset = 0
            while (offset < processedPcm.size && voiceScope.isActive) {
                val stillActive = synchronized(ttsQueueLock) { itemGen == ttsGenerationId } && isAiSpeaking
                if (!stillActive) break
                val toWrite = minOf(chunkBytes, processedPcm.size - offset)
                val written = track.write(processedPcm, offset, toWrite, AudioTrack.WRITE_BLOCKING)
                if (written <= 0) break
                offset += written
            }

            // Wait cleanly until the hardware playback head drains final syllables
            val finishedNaturally = synchronized(ttsQueueLock) { itemGen == ttsGenerationId } && isAiSpeaking
            if (finishedNaturally) {
                val drainStartMs = System.currentTimeMillis()
                var lastHead = -1
                var sameCount = 0
                while (voiceScope.isActive && System.currentTimeMillis() - drainStartMs < 1400L) {
                    val stillValid = synchronized(ttsQueueLock) { itemGen == ttsGenerationId } && isAiSpeaking
                    if (!stillValid) break
                    val head = try {
                        track.playbackHeadPosition
                    } catch (_: Exception) {
                        totalFrames
                    }
                    if (head >= totalFrames - 120) break
                    if (head == lastHead) {
                        sameCount++
                        if (sameCount >= 4) break
                    } else {
                        sameCount = 0
                        lastHead = head
                    }
                    delay(45L)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Cloud PCM playback error: ${e.message}")
        } finally {
            if (activeAudioTrack === track) {
                activeAudioTrack = null
            }
            try { track?.pause() } catch (_: Exception) {}
            try { track?.flush() } catch (_: Exception) {}
            try { track?.stop() } catch (_: Exception) {}
            try { track?.release() } catch (_: Exception) {}
        }
    }

    private fun stopCloudAudioTrackOnly() {
        val track = activeAudioTrack
        activeAudioTrack = null
        try { track?.pause() } catch (_: Exception) {}
        try { track?.flush() } catch (_: Exception) {}
        try { track?.stop() } catch (_: Exception) {}
        try { track?.release() } catch (_: Exception) {}
    }

    private fun clearCloudTtsQueue() {
        synchronized(ttsQueueLock) {
            ttsGenerationId++
            cloudTtsQueue.forEach { it.pcmDeferred.cancel() }
            cloudTtsQueue.clear()
        }
        cloudConsumerJob?.cancel()
        cloudConsumerJob = null
        _isSynthesizingSpeech.value = false
        stopCloudAudioTrackOnly()
    }

    private fun speakViaLocalAndroidTts(
        cleaned: String,
        flush: Boolean,
        voicePresetOverride: String? = null,
        expectedGenerationId: Long = synchronized(ttsQueueLock) { ttsGenerationId }
    ) {
        if (!ttsReady) {
            if (isAiSpeaking) {
                onSpeechCycleComplete()
            } else if (flush) {
                resumeListeningIfSessionActive()
            }
            return
        }

        val hasBengali = cleaned.any { it in '\u0980'..'\u09FF' }
        val speechLocale = if (hasBengali || bengaliOnlyLocked) {
            Locale.forLanguageTag("bn-BD")
        } else {
            Locale.forLanguageTag(currentLanguageTag)
        }
        val lockedOverride = enforceFemalePreset(voicePresetOverride ?: currentVoicePreset, femaleVoiceLocked)

        mainHandler.post {
            val currentGen = synchronized(ttsQueueLock) { ttsGenerationId }
            if (currentGen != expectedGenerationId) {
                return@post
            }
            stopCloudAudioTrackOnly()
            if (!shouldUseContinuousVad() && !isHeadsetConnected()) {
                cancelPendingRestart()
                cancelCurrentRecognizerOnly()
            }
            applyLanguageAndRate(speechLocale, lockedOverride)

            if (flush) {
                activeUtteranceCount = 1
                recentSpokenNormalized = cleaned.lowercase(Locale.ROOT)
            } else {
                activeUtteranceCount++
                recentSpokenNormalized = (recentSpokenNormalized + " " + cleaned.lowercase(Locale.ROOT)).takeLast(600)
            }
            _partialTranscript.value = ""
            isAiSpeaking = true
            speechStartedAtMs = System.currentTimeMillis()
            _status.value = VoiceStatus.SPEAKING
            val queueMode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val speakResult = try {
                tts?.speak(cleaned, queueMode, null, UUID.randomUUID().toString()) ?: TextToSpeech.ERROR
            } catch (e: Exception) {
                Log.w(TAG, "Local TTS speak error: ${e.message}")
                TextToSpeech.ERROR
            }
            if (speakResult != TextToSpeech.SUCCESS) {
                Log.w(TAG, "Local TTS returned error ($speakResult); recovering listening state.")
                activeUtteranceCount = (activeUtteranceCount - 1).coerceAtLeast(0)
                if (activeUtteranceCount == 0) {
                    onSpeechCycleComplete()
                }
                return@post
            }

            if (_isSessionActive.value && !_isMuted.value) {
                ensureListeningDuringSpeech()
            }
        }
    }

    fun notifyExternalSpeechStarted(spokenText: String = "") {
        mainHandler.post {
            if (!shouldUseContinuousVad() && !isHeadsetConnected()) {
                cancelPendingRestart()
                cancelCurrentRecognizerOnly()
            }
            isAiSpeaking = true
            speechStartedAtMs = System.currentTimeMillis()
            if (spokenText.isNotBlank()) {
                recentSpokenNormalized = spokenText.lowercase(Locale.ROOT).takeLast(600)
            }
            _status.value = VoiceStatus.SPEAKING
            _rmsLevel.value = 0.65f
            if (_isSessionActive.value && !_isMuted.value) {
                MyraVoiceService.startOrUpdate(
                    appContext,
                    "কথা বলছি ও শুনছি...",
                    isMuted = false
                )
                ensureListeningDuringSpeech()
            }
        }
    }

    fun notifyExternalSpeechFinished() {
        onSpeechCycleComplete()
    }

    fun resumeListeningIfSessionActive() {
        mainHandler.post {
            if (!isAiSpeaking && (continuousModeActive || wakeModeActive) && !_isMuted.value && _isSessionActive.value) {
                _status.value = if (wakeModeActive) VoiceStatus.WAKE_STANDBY else VoiceStatus.LISTENING
                if (!vadLoopActive.get()) {
                    resumeListeningEngineIfNeeded(delayMs = 0L)
                }
            }
        }
    }

    private fun ensureListeningDuringSpeech() {
        if (!_isSessionActive.value || _isMuted.value || !isAiSpeaking) return
        if (shouldUseContinuousVad()) {
            // Keep the continuous AudioRecord loop alive silently — zero restarts, zero chimes
            if (!vadLoopActive.get()) {
                startContinuousVadLoop()
            }
        } else if (isHeadsetConnected() && !isRecognizerListening) {
            scheduleLegacyRecognizerRestart(250L)
        }
    }

    private fun isHeadsetConnected(): Boolean {
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        // Exclude TYPE_BLUETOOTH_A2DP (often external speakers/car audio whose sound bleeds into phone mic)
        return devices.any { d ->
            d.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                d.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                d.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                d.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                d.type == AudioDeviceInfo.TYPE_BLE_HEADSET
        }
    }

    private fun isNetworkConnected(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun shouldUseContinuousVad(): Boolean {
        return (voiceAudioTurnHandler != null || audioTranscriber != null) && !forceOfflineMode && isNetworkConnected()
    }

    fun isLikelyEchoPublic(heard: String, triggeredViaBargeIn: Boolean): Boolean {
        val now = System.currentTimeMillis()
        val nearAiPlayback = isAiSpeaking ||
            triggeredViaBargeIn ||
            (now - lastBargeInAtMs < 1800L) ||
            (now - lastAiSpeechEndedAtMs < 2400L)
        return nearAiPlayback && !isHeadsetConnected() && isLikelySpeakerEcho(heard, checkEvenAfterStop = true)
    }

    fun interruptSpeakingForUser(notifyListener: Boolean = true) {
        clearCloudTtsQueue()
        val action = Runnable {
            isAiSpeaking = false
            activeUtteranceCount = 0
            lastAiSpeechEndedAtMs = System.currentTimeMillis()
            try {
                tts?.stop()
            } catch (_: Exception) {
            }
            if (notifyListener) {
                onBargeInCallback?.invoke()
            }
            _rmsLevel.value = 0f
            if (continuousModeActive || wakeModeActive) {
                _status.value = if (wakeModeActive) VoiceStatus.WAKE_STANDBY else VoiceStatus.LISTENING
                if (_isSessionActive.value && !_isMuted.value) {
                    MyraVoiceService.startOrUpdate(appContext, "আমি শুনছি...", isMuted = false)
                }
            } else {
                _status.value = VoiceStatus.IDLE
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run()
        } else {
            mainHandler.post(action)
        }
    }

    fun stopSpeaking() {
        clearCloudTtsQueue()
        mainHandler.post {
            isAiSpeaking = false
            activeUtteranceCount = 0
            lastAiSpeechEndedAtMs = System.currentTimeMillis()
            try {
                tts?.stop()
            } catch (_: Exception) {
            }
            onBargeInCallback?.invoke()
            _rmsLevel.value = 0f
            if (continuousModeActive || wakeModeActive) {
                _status.value = if (wakeModeActive) VoiceStatus.WAKE_STANDBY else VoiceStatus.LISTENING
                if (!_isMuted.value && !vadLoopActive.get()) {
                    resumeListeningEngineIfNeeded(delayMs = 150L)
                }
            } else {
                _status.value = VoiceStatus.IDLE
            }
        }
    }

    fun startListening(
        wakeWordLoop: Boolean = false,
        continuousConversation: Boolean = true,
        onResult: (String) -> Unit
    ) {
        _isMuted.value = false
        consecutiveNoMatchCount = 0
        wakeModeActive = wakeWordLoop
        continuousModeActive = continuousConversation
        onFinalResultCallback = onResult
        serverDisconnectRetries = 0
        activeLanguageOverride = null
        usingOnDeviceFallback = false
        _isSessionActive.value = true
        _errorMessage.value = null
        _partialTranscript.value = ""

        MyraVoiceService.startOrUpdate(
            appContext,
            when {
                isAiSpeaking -> "কথা বলছি ও শুনছি..."
                wakeWordLoop -> "\"Hey $currentAssistantName\" বলুন..."
                else -> "অন্য অ্যাপেও আমি শুনছি..."
            },
            isMuted = false
        )

        resumeListeningEngineIfNeeded(delayMs = 0L)
    }

    private fun resumeListeningEngineIfNeeded(delayMs: Long) {
        if (!_isSessionActive.value || _isMuted.value) return
        val cb = onFinalResultCallback ?: return

        if (shouldUseContinuousVad()) {
            cancelPendingRestart()
            destroyRecognizer()
            if (!vadLoopActive.get()) {
                startContinuousVadLoop()
            }
            mainHandler.post {
                _status.value = when {
                    isAiSpeaking -> VoiceStatus.SPEAKING
                    wakeModeActive -> VoiceStatus.WAKE_STANDBY
                    else -> VoiceStatus.LISTENING
                }
            }
        } else {
            if (delayMs > 0L) {
                scheduleLegacyRecognizerRestart(delayMs)
            } else {
                startLegacyRecognizerInternal(
                    wakeWordLoop = wakeModeActive,
                    continuousConversation = continuousModeActive,
                    isRetry = false,
                    onResult = cb
                )
            }
        }
    }

    /**
     * Continuous, 100% chime-free full-duplex AudioRecord pipeline with hardware AEC,
     * pre-roll ring buffer (zero clipped first syllables), natural pause detection, and instant barge-in.
     */
    private fun startContinuousVadLoop() {
        if (vadLoopActive.get()) return
        val hasMic = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            endActiveSessionWithError("Microphone permission required.")
            return
        }

        vadLoopActive.set(true)
        _isMicListeningNow.value = true

        vadLoopThread = Thread {
            val sampleRate = SAMPLE_RATE_HZ
            val frameSamples = FRAME_SAMPLES // 40ms @ 16kHz
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) {
                vadLoopActive.set(false)
                mainHandler.post {
                    _isMicListeningNow.value = false
                    endActiveSessionWithError("Audio recorder unavailable on this device.")
                }
                return@Thread
            }

            val readBuf = ShortArray(frameSamples)
            val preRollRing = ArrayDeque<ShortArray>(PRE_ROLL_FRAMES + 1)
            val utteranceSamples = ArrayList<Short>(sampleRate * 4)

            var recorder: AudioRecord? = null
            var aec: AcousticEchoCanceler? = null
            var ns: NoiseSuppressor? = null

            try {
                val bufSize = maxOf(minBuf, frameSamples * 10)
                var candidate = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize
                )
                if (candidate.state != AudioRecord.STATE_INITIALIZED) {
                    try { candidate.release() } catch (_: Exception) {}
                    candidate = AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufSize
                    )
                }
                recorder = candidate
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    vadLoopActive.set(false)
                    mainHandler.post {
                        _isMicListeningNow.value = false
                        endActiveSessionWithError("Could not initialize microphone audio.")
                    }
                    return@Thread
                }

                if (AcousticEchoCanceler.isAvailable()) {
                    aec = AcousticEchoCanceler.create(recorder.audioSessionId)?.apply { enabled = true }
                }
                if (NoiseSuppressor.isAvailable()) {
                    ns = NoiseSuppressor.create(recorder.audioSessionId)?.apply { enabled = true }
                }

                recorder.startRecording()

                var idleNoiseFloor = 120.0
                var speakingEchoFloor = 850.0
                var calibrationFrames = 0
                var prevRawSample = 0.0
                var prevHpSample = 0.0
                var onsetSpeechFrames = 0
                var bargeInFrames = 0
                var isCollectingSpeech = false
                var collectedViaBargeIn = false
                var silenceMsAfterSpeech = 0L
                var lastStrongSpeechAtMs = 0L
                var activeSpeechMs = 0L
                var voicedFrames = 0
                var peakUtteranceAmp = 0.0
                var lastRmsEmitMs = 0L
                var lastRmsVal = -1f
                val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

                while (vadLoopActive.get() && _isSessionActive.value && !_isMuted.value) {
                    val read = recorder.read(readBuf, 0, readBuf.size)
                    if (read <= 0) {
                        try { Thread.sleep(160L) } catch (_: InterruptedException) { break }
                        continue
                    }

                    val inVoipOrPhoneCall = audioManager != null && (
                        audioManager.mode == AudioManager.MODE_IN_CALL ||
                            audioManager.mode == AudioManager.MODE_IN_COMMUNICATION
                        )
                    if (inVoipOrPhoneCall && !isAiSpeaking) {
                        onsetSpeechFrames = 0
                        isCollectingSpeech = false
                        _isUserSpeaking.value = false
                        if (lastRmsVal != 0f) {
                            lastRmsVal = 0f
                            _rmsLevel.value = 0f
                        }
                        try { Thread.sleep(220L) } catch (_: InterruptedException) { break }
                        continue
                    }

                    val frameCopy = if (read == readBuf.size) readBuf.clone() else readBuf.copyOf(read)
                    val frameMs = ((read * 1000L) / sampleRate).coerceAtLeast(20L)

                    // 1-pole high-pass (~130Hz @ 16kHz) isolates vocal energy from low-frequency fan/desk rumble
                    var sumHpAbs = 0.0
                    for (i in 0 until read) {
                        val x = frameCopy[i].toDouble()
                        val hp = 0.95 * (prevHpSample + x - prevRawSample)
                        prevRawSample = x
                        prevHpSample = hp
                        sumHpAbs += abs(hp)
                    }
                    val avgAmp = sumHpAbs / read
                    val nowMs = System.currentTimeMillis()

                    if (isAiSpeaking) {
                        val headset = isHeadsetConnected()
                        if (!headset) {
                            // On loudspeaker/A2DP speaker, discard speaker bleed so MYRA never transcribes her own echo.
                            isCollectingSpeech = false
                            onsetSpeechFrames = 0
                            bargeInFrames = 0
                            voicedFrames = 0
                            utteranceSamples.clear()
                            preRollRing.clear()
                            lastAiSpeechEndedAtMs = nowMs
                            speakingEchoFloor = (speakingEchoFloor * 0.85 + avgAmp * 0.15).coerceIn(140.0, 4200.0)
                            continue
                        }

                        // On private wired/SCO headset, keep circular pre-roll hot for hands-free barge-in
                        pushPreRoll(preRollRing, frameCopy)
                        isCollectingSpeech = false
                        onsetSpeechFrames = 0

                        val elapsedSinceSpeakStart = nowMs - speechStartedAtMs
                        if (elapsedSinceSpeakStart < 450L) {
                            speakingEchoFloor = (speakingEchoFloor * 0.72 + avgAmp * 0.28).coerceIn(140.0, 4200.0)
                            bargeInFrames = 0
                            continue
                        }

                        val bargeInThreshold = maxOf(720.0, speakingEchoFloor * 1.9 + 300.0)
                        val requiredFrames = 3

                        if (avgAmp > bargeInThreshold) {
                            bargeInFrames++
                            if (bargeInFrames >= requiredFrames) {
                                bargeInFrames = 0
                                lastBargeInAtMs = nowMs
                                transcribeJob?.cancel()
                                _isTranscribing.value = false
                                interruptSpeakingForUser(notifyListener = true)

                                utteranceSamples.clear()
                                preRollRing.forEach { chunk ->
                                    for (s in chunk) utteranceSamples.add(s)
                                }
                                isCollectingSpeech = true
                                collectedViaBargeIn = true
                                silenceMsAfterSpeech = 0L
                                lastStrongSpeechAtMs = nowMs
                                activeSpeechMs = frameMs * requiredFrames
                                voicedFrames = requiredFrames
                                peakUtteranceAmp = avgAmp
                                _isUserSpeaking.value = true
                            }
                        } else {
                            bargeInFrames = (bargeInFrames - 1).coerceAtLeast(0)
                            speakingEchoFloor = (speakingEchoFloor * 0.94 + avgAmp * 0.06).coerceIn(140.0, 4200.0)
                        }
                        continue
                    }

                    val onsetThreshold = maxOf(165.0, minOf(idleNoiseFloor * 1.80 + 70.0, 1350.0))

                    if (isCollectingSpeech) {
                        for (s in frameCopy) {
                            utteranceSamples.add(s)
                        }

                        val normRms = ((avgAmp - idleNoiseFloor) / 2200.0).toFloat().coerceIn(0.14f, 1f)
                        if (nowMs - lastRmsEmitMs >= 75L && abs(normRms - lastRmsVal) >= 0.03f) {
                            lastRmsEmitMs = nowMs
                            lastRmsVal = normRms
                            _rmsLevel.value = normRms
                        }

                        // Dynamic hangover threshold prevents steady room/cafe background from trapping VAD in LISTENING
                        val noiseKeep = minOf(idleNoiseFloor * 1.30 + 45.0, 900.0)
                        val dynamicKeep = peakUtteranceAmp * 0.18
                        val continueThreshold = maxOf(125.0, noiseKeep, minOf(dynamicKeep, noiseKeep * 1.70))
                        if (avgAmp > continueThreshold) {
                            silenceMsAfterSpeech = 0L
                            activeSpeechMs += frameMs
                            voicedFrames++
                            if (avgAmp > peakUtteranceAmp) peakUtteranceAmp = avgAmp
                            if (avgAmp > maxOf(continueThreshold * 1.12, onsetThreshold * 0.78)) {
                                lastStrongSpeechAtMs = nowMs
                            }
                        } else {
                            silenceMsAfterSpeech += frameMs
                        }

                        val endByPause = silenceMsAfterSpeech >= END_SILENCE_MS
                        val endByWeakTail = (nowMs - lastStrongSpeechAtMs >= 780L) && activeSpeechMs >= MIN_ACTIVE_SPEECH_MS
                        val endByMaxLen = utteranceSamples.size >= MAX_UTTERANCE_SAMPLES

                        if (endByPause || endByWeakTail || endByMaxLen) {
                            isCollectingSpeech = false
                            _isUserSpeaking.value = false
                            onsetSpeechFrames = 0
                            _rmsLevel.value = 0.06f

                            val minPeakRequired = maxOf(210.0, minOf(idleNoiseFloor * 1.90 + 85.0, 1500.0))
                            val wasRealSpeech = activeSpeechMs >= MIN_ACTIVE_SPEECH_MS &&
                                voicedFrames >= 3 &&
                                peakUtteranceAmp >= minPeakRequired

                            if (wasRealSpeech && utteranceSamples.isNotEmpty()) {
                                val trimTailSamples = ((silenceMsAfterSpeech - 110L).coerceAtLeast(0L) * sampleRate / 1000L).toInt()
                                val keepCount = (utteranceSamples.size - trimTailSamples).coerceAtLeast(
                                    minOf(utteranceSamples.size, sampleRate / 3)
                                )
                                val pcmArray = ShortArray(keepCount) { idx -> utteranceSamples[idx] }
                                normalizePcmGainIfQuiet(pcmArray)
                                val wavBytes = encodePcm16ToWav(pcmArray, sampleRate)
                                dispatchAudioUtterance(wavBytes, triggeredViaBargeIn = collectedViaBargeIn)
                            }
                            utteranceSamples.clear()
                            preRollRing.clear()
                            voicedFrames = 0
                            collectedViaBargeIn = false
                        }
                    } else {
                        pushPreRoll(preRollRing, frameCopy)

                        // Guard against room reverb / speaker tail immediately after AI finishes speaking
                        val tailCooldownMs = if (isHeadsetConnected()) 75L else 130L
                        val inEchoTailCooldown = (nowMs - lastAiSpeechEndedAtMs) < tailCooldownMs

                        if (!inEchoTailCooldown && avgAmp > onsetThreshold) {
                            onsetSpeechFrames++
                            val rmsVal = ((avgAmp - idleNoiseFloor) / 2400.0).toFloat().coerceIn(0.10f, 0.85f)
                            if (nowMs - lastRmsEmitMs >= 75L && abs(rmsVal - lastRmsVal) >= 0.03f) {
                                lastRmsEmitMs = nowMs
                                lastRmsVal = rmsVal
                                _rmsLevel.value = rmsVal
                            }
                            if (onsetSpeechFrames >= 2) {
                                utteranceSamples.clear()
                                preRollRing.forEach { chunk ->
                                    for (s in chunk) utteranceSamples.add(s)
                                }
                                isCollectingSpeech = true
                                collectedViaBargeIn = false
                                silenceMsAfterSpeech = 0L
                                lastStrongSpeechAtMs = nowMs
                                activeSpeechMs = frameMs * 2
                                voicedFrames = 2
                                peakUtteranceAmp = avgAmp
                                onsetSpeechFrames = 0
                                _isUserSpeaking.value = true
                                mainHandler.post {
                                    if (!isAiSpeaking) {
                                        _status.value = VoiceStatus.LISTENING
                                    }
                                }
                            }
                        } else {
                            onsetSpeechFrames = 0
                            if (!inEchoTailCooldown || (nowMs - lastAiSpeechEndedAtMs) > 220L) {
                                val alpha = if (calibrationFrames < 10) {
                                    calibrationFrames++
                                    0.28
                                } else {
                                    0.08
                                }
                                idleNoiseFloor = (idleNoiseFloor * (1.0 - alpha) + avgAmp * alpha).coerceIn(45.0, 900.0)
                            }
                            val ambientRms = ((avgAmp - idleNoiseFloor) / 3000.0).toFloat().coerceIn(0f, 0.22f)
                            if (nowMs - lastRmsEmitMs >= 95L && abs(ambientRms - lastRmsVal) >= 0.025f) {
                                lastRmsEmitMs = nowMs
                                lastRmsVal = ambientRms
                                _rmsLevel.value = ambientRms
                            }
                        }
                    }
                }
            } catch (_: SecurityException) {
                mainHandler.post { endActiveSessionWithError("Microphone permission denied.") }
            } catch (e: Exception) {
                Log.w(TAG, "Continuous VAD loop error: ${e.message}")
            } finally {
                try { ns?.release() } catch (_: Exception) {}
                try { aec?.release() } catch (_: Exception) {}
                try { recorder?.stop() } catch (_: Exception) {}
                try { recorder?.release() } catch (_: Exception) {}
                vadLoopActive.set(false)
                _isUserSpeaking.value = false
                mainHandler.post {
                    if (!isRecognizerListening) {
                        _isMicListeningNow.value = false
                    }
                }
            }
        }.apply {
            isDaemon = true
            name = "myra-continuous-vad"
            start()
        }
    }

    private fun pushPreRoll(ring: ArrayDeque<ShortArray>, frame: ShortArray) {
        if (ring.size >= PRE_ROLL_FRAMES) {
            ring.removeFirst()
        }
        ring.addLast(frame)
    }

    private fun dispatchAudioUtterance(wavBytes: ByteArray, triggeredViaBargeIn: Boolean) {
        val singlePassHandler = voiceAudioTurnHandler
        val transcriber = audioTranscriber
        if (singlePassHandler == null && transcriber == null) return
        transcribeJob?.cancel()
        transcribeJob = voiceScope.launch {
            _isTranscribing.value = true
            try {
                if (!wakeModeActive && singlePassHandler != null) {
                    val handled = try {
                        singlePassHandler(wavBytes, triggeredViaBargeIn)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Single-pass voice turn fallback to STT: ${e.message}")
                        false
                    }
                    if (handled) {
                        consecutiveSttFailures = 0
                        return@launch
                    }
                }
                val activeTranscriber = transcriber ?: return@launch
                val transcript = activeTranscriber(wavBytes)?.trim().orEmpty()
                consecutiveSttFailures = 0
                if (!_isSessionActive.value || _isMuted.value) return@launch
                val cleanCheck = transcript.replace(Regex("[^\\p{L}\\p{N}:]"), "").trim()
                val isTimestampOrEmpty = transcript.isBlank() ||
                    Regex("^\\[?\\d{1,2}:\\d{2}(?::\\d{2})?\\]?$").matches(transcript) ||
                    cleanCheck.all { it.isDigit() || it == ':' }
                if (isTimestampOrEmpty) {
                    mainHandler.post {
                        if (!isAiSpeaking && _isSessionActive.value) {
                            _status.value = if (wakeModeActive) VoiceStatus.WAKE_STANDBY else VoiceStatus.LISTENING
                        }
                    }
                    return@launch
                }

                val isBengaliMode = currentLanguageTag.startsWith("bn", ignoreCase = true)
                val hasForeignScript = transcript.any { it in '\u0900'..'\u097F' || it in '\u0600'..'\u06FF' }
                val bnCount = transcript.count { it in '\u0980'..'\u09FF' }
                val latinCount = transcript.count { it in 'A'..'Z' || it in 'a'..'z' }
                val digitsOnly = latinCount == 0 && transcript.any { it.isDigit() }
                val isBanglish = GeminiAiService.isLikelyPhoneticBanglish(transcript)
                if (hasForeignScript || isBanglish || (isBengaliMode && !digitsOnly && bnCount == 0)) {
                    mainHandler.post {
                        if (!isAiSpeaking && _isSessionActive.value) {
                            _status.value = if (wakeModeActive) VoiceStatus.WAKE_STANDBY else VoiceStatus.LISTENING
                        }
                    }
                    return@launch
                }

                // Double-check against speaker echo if this came during/shortly after MYRA's speaker playback
                val now = System.currentTimeMillis()
                val nearAiPlayback = isAiSpeaking ||
                    triggeredViaBargeIn ||
                    (now - lastBargeInAtMs < 1800L) ||
                    (now - lastAiSpeechEndedAtMs < 2400L)
                if (nearAiPlayback && !isHeadsetConnected() && isLikelySpeakerEcho(transcript, checkEvenAfterStop = true)) {
                    Log.d(TAG, "Ignored speaker echo transcript: $transcript")
                    return@launch
                }

                mainHandler.post {
                    if (!_isSessionActive.value || _isMuted.value) return@post
                    _errorMessage.value = null
                    _partialTranscript.value = transcript
                    handleRecognizedText(transcript)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Audio utterance transcription failed: ${e.message}")
                consecutiveSttFailures++
                mainHandler.post {
                    if (!_isSessionActive.value || _isMuted.value) return@post
                    // If network dropped mid-call or cloud STT keeps failing, gracefully fall back to SpeechRecognizer
                    if (!isNetworkConnected() || consecutiveSttFailures >= 3) {
                        if (consecutiveSttFailures >= 3) {
                            _errorMessage.value = e.localizedMessage?.take(140)
                                ?: "Cloud voice STT unavailable — switched to device speech listener."
                        }
                        stopVadLoop()
                        resumeListeningEngineIfNeeded(delayMs = 250L)
                    } else {
                        if (consecutiveSttFailures >= 2) {
                            _errorMessage.value = e.localizedMessage?.take(140)
                                ?: "Couldn't transcribe voice right now. Please speak again."
                        }
                        if (!isAiSpeaking) {
                            _status.value = if (wakeModeActive) VoiceStatus.WAKE_STANDBY else VoiceStatus.LISTENING
                        }
                    }
                }
            } finally {
                _isTranscribing.value = false
            }
        }
    }

    private fun handleRecognizedText(spoken: String) {
        if (wakeModeActive) {
            val lower = spoken.lowercase(Locale.ROOT)
            val customName = currentAssistantName.lowercase(Locale.ROOT)
            val wakeTriggered = lower.contains("myra") ||
                lower.contains("hey myra") ||
                lower.contains("মাইরা") ||
                lower.contains("মায়রা") ||
                (customName.isNotBlank() && lower.contains(customName))
            if (wakeTriggered) {
                val stripped = spoken
                    .replace(Regex("(?i)hey\\s+myra[,:\\s]*"), "")
                    .replace(Regex("(?i)myra[,:\\s]*"), "")
                    .replace("মাইরা", "")
                    .replace("মায়রা", "")
                    .let { txt ->
                        if (customName.isNotBlank() && customName != "myra") {
                            txt.replace(Regex("(?i)hey\\s+${Regex.escape(customName)}[,:\\s]*"), "")
                                .replace(Regex("(?i)${Regex.escape(customName)}[,:\\s]*"), "")
                        } else txt
                    }
                    .trim()
                if (stripped.isNotBlank()) {
                    _status.value = VoiceStatus.IDLE
                    onFinalResultCallback?.invoke(stripped)
                } else {
                    _partialTranscript.value = ""
                    speak("হ্যাঁ বলুন, আমি শুনছি!")
                }
            } else {
                _partialTranscript.value = ""
                if (!vadLoopActive.get()) {
                    scheduleLegacyRecognizerRestart(380L)
                }
            }
        } else {
            _status.value = VoiceStatus.IDLE
            onFinalResultCallback?.invoke(spoken)
        }
    }

    private fun normalizePcmGainIfQuiet(samples: ShortArray) {
        if (samples.isEmpty()) return
        var sum = 0L
        for (s in samples) sum += s
        val dcOffset = (sum / samples.size).toInt()
        var maxAbs = 0
        for (i in samples.indices) {
            val centered = (samples[i].toInt() - dcOffset).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            samples[i] = centered.toShort()
            val a = abs(centered)
            if (a > maxAbs) maxAbs = a
        }
        if (maxAbs in 600..10500) {
            val gain = minOf(3.6, 15000.0 / maxAbs.toDouble())
            for (i in samples.indices) {
                val scaled = (samples[i] * gain).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                samples[i] = scaled.toShort()
            }
        }
    }

    private fun stopVadLoop() {
        vadLoopActive.set(false)
        try {
            vadLoopThread?.interrupt()
        } catch (_: Exception) {
        }
        vadLoopThread = null
        transcribeJob?.cancel()
        transcribeJob = null
        _isTranscribing.value = false
        _isUserSpeaking.value = false
        if (!isRecognizerListening) {
            _isMicListeningNow.value = false
        }
    }

    private fun encodePcm16ToWav(pcmSamples: ShortArray, sampleRate: Int): ByteArray {
        val byteDataLen = pcmSamples.size * 2
        val totalDataLen = byteDataLen + 36
        val out = ByteArrayOutputStream(44 + byteDataLen)

        // RIFF header
        out.write(byteArrayOf('R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte()))
        writeIntLE(out, totalDataLen)
        out.write(byteArrayOf('W'.code.toByte(), 'A'.code.toByte(), 'V'.code.toByte(), 'E'.code.toByte()))
        // fmt chunk
        out.write(byteArrayOf('f'.code.toByte(), 'm'.code.toByte(), 't'.code.toByte(), ' '.code.toByte()))
        writeIntLE(out, 16) // Subchunk1Size (PCM)
        writeShortLE(out, 1) // AudioFormat = PCM
        writeShortLE(out, 1) // NumChannels = Mono
        writeIntLE(out, sampleRate)
        writeIntLE(out, sampleRate * 2) // ByteRate
        writeShortLE(out, 2) // BlockAlign
        writeShortLE(out, 16) // BitsPerSample
        // data chunk
        out.write(byteArrayOf('d'.code.toByte(), 'a'.code.toByte(), 't'.code.toByte(), 'a'.code.toByte()))
        writeIntLE(out, byteDataLen)

        for (sample in pcmSamples) {
            val v = sample.toInt()
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
        }
        return out.toByteArray()
    }

    private fun writeIntLE(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value shr 8) and 0xFF)
        out.write((value shr 16) and 0xFF)
        out.write((value shr 24) and 0xFF)
    }

    private fun writeShortLE(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value shr 8) and 0xFF)
    }

    // -------------------------------------------------------------------------
    // Offline SpeechRecognizer Fallback (used only when internet is unavailable)
    // -------------------------------------------------------------------------

    private fun startLegacyRecognizerInternal(
        wakeWordLoop: Boolean,
        continuousConversation: Boolean,
        isRetry: Boolean,
        onResult: (String) -> Unit
    ) {
        wakeModeActive = wakeWordLoop
        continuousModeActive = continuousConversation
        onFinalResultCallback = onResult
        if (!isRetry) {
            serverDisconnectRetries = 0
            consecutiveNoMatchCount = 0
            activeLanguageOverride = null
            usingOnDeviceFallback = false
        }
        if (_isMuted.value) return
        if (isAiSpeaking && !isHeadsetConnected()) return

        mainHandler.post {
            cancelPendingRestart()
            val onDeviceAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
            val cloudAvailable = SpeechRecognizer.isRecognitionAvailable(appContext)

            if (!onDeviceAvailable && !cloudAvailable) {
                endActiveSessionWithError("No internet connection for live voice, and offline speech pack is unavailable.")
                return@post
            }
            if (isRecognizerListening) return@post

            val preferOnDevice = onDeviceAvailable && (!isNetworkConnected() || usingOnDeviceFallback)
            val recognizer = getOrCreateRecognizer(useOnDevice = preferOnDevice)
            if (recognizer == null) {
                endActiveSessionWithError("Could not initialize speech recognizer on this device.")
                return@post
            }

            val langTag = activeLanguageOverride ?: currentLanguageTag
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
                putExtra("android.speech.extra.ONLY_RETURN_LANGUAGE_PREFERENCE", true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                if (!isNetworkConnected()) {
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                }
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 7500L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2200L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2200L)
            }
            try {
                isRecognizerListening = true
                _isMicListeningNow.value = true
                recognizer.startListening(intent)
            } catch (_: Exception) {
                isRecognizerListening = false
                _isMicListeningNow.value = false
                destroyRecognizer()
                if (serverDisconnectRetries < 2 && (continuousModeActive || wakeModeActive)) {
                    serverDisconnectRetries++
                    scheduleLegacyRecognizerRestart(650L)
                } else {
                    endActiveSessionWithError("Speech recognizer could not start. Please type below or retry.")
                }
            }
        }
    }

    private fun getOrCreateRecognizer(useOnDevice: Boolean): SpeechRecognizer? {
        speechRecognizer?.let { return it }
        val created = try {
            if (useOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
            ) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
            } else if (SpeechRecognizer.isRecognitionAvailable(appContext)) {
                SpeechRecognizer.createSpeechRecognizer(appContext)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
            ) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } ?: return null

        created.setRecognitionListener(buildRecognitionListener())
        speechRecognizer = created
        return created
    }

    private fun isLikelySpeakerEcho(heard: String, checkEvenAfterStop: Boolean = false): Boolean {
        if (!isAiSpeaking && !checkEvenAfterStop) return false
        val cleanHeard = heard.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .trim()
        if (cleanHeard.isBlank()) return true

        val interruptWords = listOf(
            "থামো", "দাঁড়াও", "স্টপ", "চুপ", "ব্রেক", "শোনো", "ব্যাক", "হোম",
            "stop", "wait", "cancel", "quiet", "shut up", "pause", "back", "home"
        )
        if (interruptWords.any { cleanHeard.contains(it) }) return false

        val spokenNorm = recentSpokenNormalized
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .trim()
        if (spokenNorm.isBlank()) return false
        if (spokenNorm.contains(cleanHeard)) return true

        val heardWords = cleanHeard.split(Regex("\\s+")).filter { it.length >= 2 }
        if (heardWords.isEmpty()) return false
        val spokenWordSet = spokenNorm.split(Regex("\\s+")).toSet()
        val matchCount = heardWords.count { it in spokenWordSet }
        val overlapRatio = matchCount.toFloat() / heardWords.size.toFloat()
        return if (checkEvenAfterStop) overlapRatio >= 0.55f else overlapRatio >= 0.40f
    }

    private fun buildRecognitionListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            serverDisconnectRetries = 0
            _isMicListeningNow.value = true
            if (!isAiSpeaking) {
                _status.value = if (wakeModeActive) VoiceStatus.WAKE_STANDBY else VoiceStatus.LISTENING
                if (_isSessionActive.value) {
                    MyraVoiceService.startOrUpdate(
                        appContext,
                        if (wakeModeActive) "\"Hey $currentAssistantName\" বলুন..." else "আমি শুনছি...",
                        isMuted = _isMuted.value
                    )
                }
            }
        }

        override fun onBeginningOfSpeech() {
            serverDisconnectRetries = 0
            consecutiveNoMatchCount = 0
            _isUserSpeaking.value = true
            if (!isAiSpeaking) {
                _status.value = VoiceStatus.LISTENING
            }
        }

        override fun onRmsChanged(rmsdB: Float) {
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.08f, 1f)
            if (!isAiSpeaking) {
                _rmsLevel.value = normalized
            }
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            _isUserSpeaking.value = false
            if (!isAiSpeaking) {
                _rmsLevel.value = 0.1f
            }
        }

        override fun onError(error: Int) {
            isRecognizerListening = false
            _isUserSpeaking.value = false
            if (!vadLoopActive.get()) {
                _isMicListeningNow.value = false
            }
            if (!isAiSpeaking) {
                _rmsLevel.value = 0f
            }
            if (shouldUseContinuousVad()) {
                resumeListeningEngineIfNeeded(delayMs = 0L)
                return
            }
            if (error == SpeechRecognizer.ERROR_CLIENT) {
                if (isAiSpeaking && isHeadsetConnected() && _isSessionActive.value && !_isMuted.value) {
                    scheduleLegacyRecognizerRestart(450L)
                }
                return
            }

            val keepLooping = continuousModeActive || wakeModeActive

            if ((error == 12 || error == 13) && activeLanguageOverride == null && currentLanguageTag != "en-US") {
                activeLanguageOverride = if (bengaliOnlyLocked || currentLanguageTag.startsWith("bn", ignoreCase = true)) {
                    if (currentLanguageTag.equals("bn-IN", ignoreCase = true)) "bn-BD" else "bn-IN"
                } else {
                    "en-US"
                }
                destroyRecognizer()
                scheduleLegacyRecognizerRestart(350L)
                return
            }

            if (error == 11 || error == 15 || error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                destroyRecognizer()
                if (serverDisconnectRetries < 2) {
                    serverDisconnectRetries++
                    if (error == 11 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
                    ) {
                        usingOnDeviceFallback = true
                    }
                    val backoffMs = if (error == 15) 1200L else 600L * serverDisconnectRetries
                    scheduleLegacyRecognizerRestart(backoffMs)
                } else {
                    endActiveSessionWithError(mapSpeechError(error))
                }
                return
            }

            val softTimeout = error == SpeechRecognizer.ERROR_NO_MATCH ||
                error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                error == SpeechRecognizer.ERROR_AUDIO

            if (keepLooping && softTimeout) {
                if (isAiSpeaking && !isHeadsetConnected()) return
                consecutiveNoMatchCount++
                val delayMs = when {
                    consecutiveNoMatchCount <= 1 -> 550L
                    consecutiveNoMatchCount == 2 -> 1100L
                    else -> 2000L
                }
                scheduleLegacyRecognizerRestart(delayMs)
            } else {
                endActiveSessionWithError(mapSpeechError(error))
            }
        }

        override fun onResults(results: Bundle?) {
            isRecognizerListening = false
            _isUserSpeaking.value = false
            if (!vadLoopActive.get()) {
                _isMicListeningNow.value = false
            }
            if (!isAiSpeaking) {
                _rmsLevel.value = 0f
            }
            serverDisconnectRetries = 0
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            val isBnLang = currentLanguageTag.startsWith("bn", ignoreCase = true)
            val rawSpoken = if (isBnLang) {
                matches.firstOrNull { cand ->
                    cand.any { it in '\u0980'..'\u09FF' } &&
                        cand.none { it in '\u0900'..'\u097F' || it in '\u0600'..'\u06FF' }
                } ?: matches.firstOrNull { cand ->
                    cand.none { it in '\u0900'..'\u097F' || it in '\u0600'..'\u06FF' } &&
                        !GeminiAiService.isLikelyPhoneticBanglish(cand)
                }.orEmpty()
            } else {
                matches.firstOrNull { !GeminiAiService.isLikelyPhoneticBanglish(it) }?.trim().orEmpty()
            }
            val spoken = rawSpoken.trim()
            _partialTranscript.value = ""

            if (spoken.isNotBlank()) {
                consecutiveNoMatchCount = 0
                if (isAiSpeaking) {
                    if (isLikelySpeakerEcho(spoken) || System.currentTimeMillis() - speechStartedAtMs < 550L) {
                        if (isHeadsetConnected()) {
                            scheduleLegacyRecognizerRestart(300L)
                        }
                        return
                    }
                    interruptSpeakingForUser()
                }
                handleRecognizedText(spoken)
            } else if (continuousModeActive || wakeModeActive) {
                consecutiveNoMatchCount++
                val delayMs = if (consecutiveNoMatchCount <= 1) 550L else 1400L
                scheduleLegacyRecognizerRestart(delayMs)
            } else {
                _status.value = VoiceStatus.IDLE
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            val isBnLang = currentLanguageTag.startsWith("bn", ignoreCase = true)
            val partial = if (isBnLang) {
                matches.firstOrNull { cand -> cand.any { it in '\u0980'..'\u09FF' } }?.trim().orEmpty()
            } else {
                matches.firstOrNull().orEmpty().trim()
            }
            if (partial.isBlank()) return

            if (isAiSpeaking) {
                val wordCount = partial.split(Regex("\\s+")).filter { it.length >= 2 }.size
                if (wordCount >= 2 &&
                    System.currentTimeMillis() - speechStartedAtMs > 600L &&
                    !isLikelySpeakerEcho(partial)
                ) {
                    _partialTranscript.value = partial
                    interruptSpeakingForUser()
                }
            } else {
                _partialTranscript.value = partial
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun scheduleLegacyRecognizerRestart(delayMs: Long) {
        if (_isMuted.value) return
        if (shouldUseContinuousVad()) {
            resumeListeningEngineIfNeeded(delayMs = 0L)
            return
        }
        if (isAiSpeaking && !isHeadsetConnected()) return
        cancelPendingRestart()
        val task = Runnable {
            pendingRestartRunnable = null
            val cb = onFinalResultCallback
            if ((continuousModeActive || wakeModeActive) &&
                _isSessionActive.value &&
                !_isMuted.value &&
                cb != null &&
                !isRecognizerListening
            ) {
                startLegacyRecognizerInternal(
                    wakeWordLoop = wakeModeActive,
                    continuousConversation = continuousModeActive,
                    isRetry = true,
                    onResult = cb
                )
            }
        }
        pendingRestartRunnable = task
        mainHandler.postDelayed(task, delayMs)
    }

    private fun cancelPendingRestart() {
        pendingRestartRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingRestartRunnable = null
    }

    private fun endActiveSessionWithError(message: String) {
        cancelPendingRestart()
        stopVadLoop()
        wakeModeActive = false
        continuousModeActive = false
        isAiSpeaking = false
        activeUtteranceCount = 0
        _isSessionActive.value = false
        _isMicListeningNow.value = false
        _isUserSpeaking.value = false
        _isTranscribing.value = false
        _status.value = VoiceStatus.IDLE
        _rmsLevel.value = 0f
        _partialTranscript.value = ""
        _errorMessage.value = message
        destroyRecognizer()
        MyraVoiceService.stop(appContext)
    }

    fun stopListening() {
        wakeModeActive = false
        continuousModeActive = false
        isAiSpeaking = false
        activeUtteranceCount = 0
        _isSessionActive.value = false
        _isMuted.value = false
        clearCloudTtsQueue()
        stopVadLoop()
        _isMicListeningNow.value = false
        MyraVoiceService.stop(appContext)
        mainHandler.post {
            cancelPendingRestart()
            try {
                tts?.stop()
            } catch (_: Exception) {
            }
            onBargeInCallback?.invoke()
            destroyRecognizer()
            _status.value = VoiceStatus.IDLE
            _rmsLevel.value = 0f
            _partialTranscript.value = ""
        }
    }

    private fun cancelCurrentRecognizerOnly() {
        if (!isRecognizerListening) return
        isRecognizerListening = false
        if (!vadLoopActive.get()) {
            _isMicListeningNow.value = false
        }
        try {
            speechRecognizer?.cancel()
        } catch (_: Exception) {
            destroyRecognizer()
        }
    }

    private fun destroyRecognizer() {
        isRecognizerListening = false
        if (!vadLoopActive.get()) {
            _isMicListeningNow.value = false
        }
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        } finally {
            speechRecognizer = null
        }
    }

    private fun mapSpeechError(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error. Check mic permissions or emulator audio."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech network error. Check internet connection."
        SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Tap mic and try again."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech service busy. Please tap mic again in a moment."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected."
        11 -> "Google Speech service disconnected. Ensure Google App speech services are enabled, or type your message below."
        12, 13 -> "Selected voice language pack is missing. Switched fallback or download language in Google settings."
        15 -> "Too many voice requests right now. Please wait a moment and tap mic again."
        else -> "Speech recognition error ($code)."
    }

    fun release() {
        wakeModeActive = false
        continuousModeActive = false
        isAiSpeaking = false
        _isSessionActive.value = false
        clearCloudTtsQueue()
        stopVadLoop()
        _isMicListeningNow.value = false
        MyraVoiceService.onStopRequested = null
        MyraVoiceService.onToggleMuteRequested = null
        MyraVoiceService.onInterruptRequested = null
        MyraVoiceService.stop(appContext)
        mainHandler.post {
            cancelPendingRestart()
            destroyRecognizer()
        }
        tts?.stop()
        tts?.shutdown()
        tts = null
        voiceScope.cancel()
        synchronized(Companion) {
            if (INSTANCE === this@VoiceEngine) {
                INSTANCE = null
            }
        }
    }

    companion object {
        private const val TAG = "VoiceEngine"
        private const val SAMPLE_RATE_HZ = 16000
        private const val FRAME_SAMPLES = 640 // 40ms @ 16kHz
        private const val PRE_ROLL_FRAMES = 12 // ~480ms circular pre-roll
        private const val END_SILENCE_MS = 450L
        private const val MIN_ACTIVE_SPEECH_MS = 180L
        private const val MAX_UTTERANCE_SAMPLES = SAMPLE_RATE_HZ * 15

        @Volatile
        private var INSTANCE: VoiceEngine? = null

        fun getInstance(context: Context): VoiceEngine {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: VoiceEngine(context.applicationContext).also { INSTANCE = it }
            }
        }

        fun sanitizeForNaturalSpeech(raw: String): String {
            val cleaned = raw
                .replace(Regex("\\[([^\\]]+)\\]\\(https?://[^)]+\\)"), "$1")
                .replace(Regex("https?://\\S+"), "")
                .replace(Regex("(?m)^\\s*[\\p{L}\\p{N}_ ]{1,24}:\\s+"), "")
                .replace(Regex("(?m)^\\s*[-*•⚡]+\\s+"), ", ")
                .replace(Regex("(?m)^\\s*\\d+\\.\\s+"), ", ")
                .replace(Regex("\\s+/\\s+"), ", ")
                .replace(Regex("[\\uD83C-\\uDBFF\\uDC00-\\uDFFF]+"), " ")
                .replace(Regex("[\\u2600-\\u27BF\\uFE0F]"), " ")
                .replace(Regex("[*#`_~|<>⚡•\\[\\](){}]"), " ")
                .replace(Regex("\\s*([।.!?])\\s*"), "$1 ")
                .replace(Regex("\\.{2,}"), ".")
                .replace(Regex(",\\s*,"), ",")
                .replace(Regex("\\s+"), " ")
                .trim()
                .trimStart(',', '.', '।', ' ')
                .trim()
            if (cleaned.none { it.isLetterOrDigit() }) {
                return ""
            }
            return cleaned
        }
    }
}
