package com.example.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.ScreenSnapshot
import com.example.data.model.UiState
import com.example.data.model.VisionAnalysisResult
import com.example.service.GeminiAiService
import com.example.service.MyraAccessibilityService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class VisionMode(val label: String, val promptHint: String) {
    OBJECT_DETECTION("Objects", "Object Detection and spatial inventory"),
    SCENE("Scene", "Scene Understanding, lighting, context, and environment"),
    VISUAL_QA("Visual Q&A", "Direct Visual Question Answering"),
    OCR_TEXT("OCR Text", "Exact OCR text extraction and document parsing")
}

class VisionScreenViewModel(
    private val geminiService: GeminiAiService
) : ViewModel() {

    val accessibilityConnected: StateFlow<Boolean> = MyraAccessibilityService.isConnected
    val liveScreenSnapshot: StateFlow<ScreenSnapshot?> = MyraAccessibilityService.latestSnapshot

    private val _selectedVisionMode = MutableStateFlow(VisionMode.SCENE)
    val selectedVisionMode: StateFlow<VisionMode> = _selectedVisionMode.asStateFlow()

    private val _capturedBitmap = MutableStateFlow<Bitmap?>(null)
    val capturedBitmap: StateFlow<Bitmap?> = _capturedBitmap.asStateFlow()

    private val _visionState = MutableStateFlow<UiState<VisionAnalysisResult>?>(null)
    val visionState: StateFlow<UiState<VisionAnalysisResult>?> = _visionState.asStateFlow()

    private val _screenAnalysisState = MutableStateFlow<UiState<String>?>(null)
    val screenAnalysisState: StateFlow<UiState<String>?> = _screenAnalysisState.asStateFlow()

    fun setVisionMode(mode: VisionMode) {
        _selectedVisionMode.value = mode
    }

    fun setBitmapAndAnalyze(bitmap: Bitmap, question: String) {
        _capturedBitmap.value = bitmap
        analyzeCurrentBitmap(question)
    }

    fun analyzeCurrentBitmap(question: String) {
        val bitmap = _capturedBitmap.value ?: return
        val mode = _selectedVisionMode.value
        viewModelScope.launch {
            _visionState.value = UiState.Loading
            try {
                val result = geminiService.analyzeBitmap(bitmap, mode.promptHint, question)
                _visionState.value = UiState.Success(result)
            } catch (e: TimeoutCancellationException) {
                _visionState.value = UiState.Error("Vision analysis timed out. Try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Vision analysis failed", e)
                _visionState.value = UiState.Error(e.localizedMessage ?: "Vision analysis failed.")
            }
        }
    }

    fun refreshLiveScreen() {
        MyraAccessibilityService.refreshSnapshot()
    }

    fun analyzeLiveScreenTree(question: String) {
        val snapshot = liveScreenSnapshot.value
        if (snapshot == null) {
            _screenAnalysisState.value = UiState.Error(
                "No live screen tree captured yet. Enable MYRA Accessibility Service or pick a screenshot below."
            )
            return
        }
        viewModelScope.launch {
            _screenAnalysisState.value = UiState.Loading
            try {
                val analysis = geminiService.analyzeScreenTree(
                    appLabel = snapshot.appLabel,
                    packageName = snapshot.packageName,
                    windowTitle = snapshot.windowTitle,
                    extractedText = snapshot.extractedText,
                    clickables = snapshot.clickableElements,
                    question = question
                )
                _screenAnalysisState.value = UiState.Success(analysis)
            } catch (e: TimeoutCancellationException) {
                _screenAnalysisState.value = UiState.Error("Screen analysis timed out.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Screen tree analysis failed", e)
                _screenAnalysisState.value = UiState.Error(e.localizedMessage ?: "Screen analysis failed.")
            }
        }
    }

    fun analyzeScreenshotBitmap(bitmap: Bitmap, question: String) {
        viewModelScope.launch {
            _screenAnalysisState.value = UiState.Loading
            try {
                val result = geminiService.analyzeBitmap(
                    bitmap = bitmap,
                    modePrompt = "Mobile Screen UI Understanding, OCR text extraction, detected app/window, and smart next navigation actions",
                    question = question
                )
                val formatted = buildString {
                    appendLine("Scene / Screen: ${result.sceneType}")
                    appendLine()
                    appendLine(result.summary)
                    if (result.extractedText.isNotBlank()) {
                        appendLine("\n--- Extracted OCR Text ---")
                        appendLine(result.extractedText)
                    }
                    if (result.detectedObjects.isNotEmpty()) {
                        appendLine("\n--- UI Elements ---")
                        appendLine(result.detectedObjects.joinToString(" • "))
                    }
                    if (result.suggestedAction.isNotBlank()) {
                        appendLine("\n--- Smart Navigation ---")
                        appendLine(result.suggestedAction)
                    }
                }
                _screenAnalysisState.value = UiState.Success(formatted)
            } catch (e: TimeoutCancellationException) {
                _screenAnalysisState.value = UiState.Error("Screenshot analysis timed out.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Screenshot analysis failed", e)
                _screenAnalysisState.value = UiState.Error(e.localizedMessage ?: "Screenshot analysis failed.")
            }
        }
    }

    private companion object {
        const val TAG = "VisionScreenVM"
    }
}
