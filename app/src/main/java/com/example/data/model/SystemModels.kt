package com.example.data.model

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class SystemTelemetry(
    val ramUsedMb: Long = 0L,
    val ramTotalMb: Long = 0L,
    val storageFreeGb: Double = 0.0,
    val storageTotalGb: Double = 0.0,
    val batteryPercent: Int = 0,
    val isCharging: Boolean = false,
    val batteryTempC: Float = 0f,
    val cpuCores: Int = 1,
    val networkLabel: String = "Offline",
    val mediaVolume: Int = 0,
    val mediaMaxVolume: Int = 15,
    val ringVolume: Int = 0,
    val ringMaxVolume: Int = 7,
    val alarmVolume: Int = 0,
    val alarmMaxVolume: Int = 7,
    val appBrightness: Float = 0.7f
)

data class InstalledAppInfo(
    val label: String,
    val packageName: String
)

data class WorkspaceFile(
    val name: String,
    val relativePath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long
)

data class ScreenSnapshot(
    val packageName: String,
    val appLabel: String,
    val windowTitle: String,
    val extractedText: String,
    val clickableElements: List<String>,
    val capturedAtMs: Long
)

data class ContactEntry(
    val id: String,
    val name: String,
    val phoneNumber: String
)

data class NewsArticle(
    val title: String,
    val source: String,
    val url: String,
    val snippet: String
)

data class SmartReplySet(
    val casual: String,
    val professional: String,
    val concise: String
)

data class VisionAnalysisResult(
    val summary: String,
    val detectedObjects: List<String>,
    val extractedText: String,
    val sceneType: String,
    val suggestedAction: String
)

data class WebsiteGenerationResult(
    val title: String,
    val htmlCode: String,
    val cssCode: String,
    val jsCode: String,
    val deployGuide: String
)

data class AssistantCommandAction(
    val intentType: String,
    val target: String,
    val value: String,
    val assistantReply: String,
    val memoryToSaveTitle: String?,
    val memoryToSaveContent: String?,
    val memoryCategory: String?,
    val profileUpdateField: String? = null,
    val profileUpdateValue: String? = null
)
