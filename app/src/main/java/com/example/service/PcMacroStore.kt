package com.example.service

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

enum class PcMacroStepType {
    MOVE,
    LEFT_CLICK,
    RIGHT_CLICK,
    MIDDLE_CLICK,
    DOUBLE_CLICK,
    SCROLL,
    SHORTCUT,
    SPECIAL_KEY,
    TYPE_TEXT,
    CONSUMER,
    PC_LAUNCH,
    PRESET_WORKFLOW
}

data class PcMacroStep(
    val id: String = UUID.randomUUID().toString(),
    val type: PcMacroStepType,
    val dx: Int = 0,
    val dy: Int = 0,
    val wheel: Int = 0,
    val arg: String = "",
    val pressEnter: Boolean = false,
    val delayAfterMs: Long = 1000L
) {
    fun isMoveOnly(): Boolean = type == PcMacroStepType.MOVE

    fun displayTitle(): String = when (type) {
        PcMacroStepType.MOVE -> "Move Mouse (${dx}, ${dy})"
        PcMacroStepType.LEFT_CLICK -> "Left Click"
        PcMacroStepType.RIGHT_CLICK -> "Right Click"
        PcMacroStepType.MIDDLE_CLICK -> "Middle Click"
        PcMacroStepType.DOUBLE_CLICK -> "Double Click"
        PcMacroStepType.SCROLL -> if (wheel >= 0) "Scroll Up (+$wheel)" else "Scroll Down ($wheel)"
        PcMacroStepType.SHORTCUT -> when (arg.lowercase(Locale.ROOT)) {
            "copy", "ctrl_c" -> "Copy (Ctrl+C)"
            "paste", "ctrl_v" -> "Paste (Ctrl+V)"
            "cut", "ctrl_x" -> "Cut (Ctrl+X)"
            "select_all", "ctrl_a" -> "Select All (Ctrl+A)"
            "undo", "ctrl_z" -> "Undo (Ctrl+Z)"
            "redo", "ctrl_y" -> "Redo (Ctrl+Y)"
            "save", "ctrl_s" -> "Save (Ctrl+S)"
            "close_tab", "ctrl_w" -> "Close Tab (Ctrl+W)"
            "alt_tab" -> "Switch Window (Alt+Tab)"
            "alt_f4" -> "Close Window (Alt+F4)"
            "win_run", "win_r" -> "Run Dialog (Win+R)"
            "desktop", "win_d" -> "Show Desktop (Win+D)"
            "lock", "win_l" -> "Lock PC (Win+L)"
            "explorer", "win_e" -> "File Explorer (Win+E)"
            "task_mgr" -> "Task Manager"
            else -> "Shortcut: $arg"
        }
        PcMacroStepType.SPECIAL_KEY -> "Key: ${arg.uppercase(Locale.ROOT)}"
        PcMacroStepType.TYPE_TEXT -> {
            val preview = if (arg.length > 24) "${arg.take(24)}..." else arg
            "Type: \"$preview\"${if (pressEnter) " + Enter" else ""}"
        }
        PcMacroStepType.CONSUMER -> "Remote: ${arg.replace('_', ' ')}"
        PcMacroStepType.PC_LAUNCH -> "Win+R Launch: $arg"
        PcMacroStepType.PRESET_WORKFLOW -> "Preset: ${arg.replace('_', ' ')}"
    }
}

data class PcMacroWorkflow(
    val id: String = "pcm_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}",
    val sequenceNumber: Int = 1,
    val name: String,
    val steps: List<PcMacroStep>,
    val defaultClickDelayMs: Long = 1000L,
    val runCount: Long = 0L,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class PcMacroChainItem(
    val entryId: String = "ch_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}",
    val macroId: String,
    val delayAfterMs: Long = 2000L
)

data class PcMacroRecorderState(
    val isRecording: Boolean = false,
    val pendingName: String = "",
    val recordedSteps: List<PcMacroStep> = emptyList(),
    val defaultClickDelayMs: Long = 1000L,
    val isRepeating: Boolean = false,
    val isRunningOnce: Boolean = false,
    val isChainActive: Boolean = false,
    val isChainWaiting: Boolean = false,
    val activeChainIndex: Int = 0,
    val totalChainItems: Int = 0,
    val activeMacroId: String? = null,
    val activeMacroName: String? = null,
    val currentLoopCount: Int = 0,
    val currentStepIndex: Int = 0,
    val totalSteps: Int = 0,
    val statusText: String = ""
)

class PcMacroStore private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ioMutex = Mutex()
    private val storeFile = File(appContext.filesDir, FILE_NAME)

    private val _macros = MutableStateFlow<List<PcMacroWorkflow>>(emptyList())
    val macros: StateFlow<List<PcMacroWorkflow>> = _macros.asStateFlow()

    private val _chain = MutableStateFlow<List<PcMacroChainItem>>(emptyList())
    val chain: StateFlow<List<PcMacroChainItem>> = _chain.asStateFlow()

    init {
        loadFromDiskSync()
    }

    fun addMacro(workflow: PcMacroWorkflow): PcMacroWorkflow {
        val cleaned = _macros.value.filterNot { it.id == workflow.id }
        val appended = renumber(cleaned + workflow)
        _macros.value = appended
        persistBothAsync(appended, _chain.value)
        return appended.last()
    }

    fun updateMacro(workflow: PcMacroWorkflow) {
        val updated = renumber(_macros.value.map { if (it.id == workflow.id) workflow else it })
        _macros.value = updated
        persistBothAsync(updated, _chain.value)
    }

    fun addStepToMacro(macroId: String, step: PcMacroStep) {
        val current = getById(macroId) ?: return
        updateMacro(current.copy(steps = current.steps + step))
    }

    fun incrementRunCount(macroId: String) {
        val updated = _macros.value.map {
            if (it.id == macroId) it.copy(runCount = it.runCount + 1L) else it
        }
        _macros.value = updated
        persistBothAsync(updated, _chain.value)
    }

    fun deleteMacro(macroId: String) {
        val updatedMacros = renumber(_macros.value.filterNot { it.id == macroId })
        val updatedChain = _chain.value.filterNot { it.macroId == macroId }
        _macros.value = updatedMacros
        _chain.value = updatedChain
        persistBothAsync(updatedMacros, updatedChain)
    }

    fun getById(macroId: String): PcMacroWorkflow? = _macros.value.firstOrNull { it.id == macroId }

    // --- Sequential Workflow Chain Management ---

    fun appendToChain(macroId: String, delayAfterMs: Long = 2000L) {
        if (getById(macroId) == null) return
        val item = PcMacroChainItem(
            macroId = macroId,
            delayAfterMs = delayAfterMs.coerceIn(0L, 300_000L)
        )
        val updated = _chain.value + item
        _chain.value = updated
        persistBothAsync(_macros.value, updated)
    }

    fun fillChainSequential(delayAfterMs: Long = 2000L) {
        val clamped = delayAfterMs.coerceIn(0L, 300_000L)
        val updated = _macros.value.map { wf ->
            PcMacroChainItem(macroId = wf.id, delayAfterMs = clamped)
        }
        _chain.value = updated
        persistBothAsync(_macros.value, updated)
    }

    fun moveChainItem(index: Int, delta: Int) {
        val current = _chain.value.toMutableList()
        val target = index + delta
        if (index !in current.indices || target !in current.indices) return
        val moved = current.removeAt(index)
        current.add(target, moved)
        _chain.value = current
        persistBothAsync(_macros.value, current)
    }

    fun updateChainItemDelay(entryId: String, delayAfterMs: Long) {
        val clamped = delayAfterMs.coerceIn(0L, 300_000L)
        val updated = _chain.value.map { item ->
            if (item.entryId == entryId) item.copy(delayAfterMs = clamped) else item
        }
        _chain.value = updated
        persistBothAsync(_macros.value, updated)
    }

    fun removeChainItem(entryId: String) {
        val updated = _chain.value.filterNot { it.entryId == entryId }
        _chain.value = updated
        persistBothAsync(_macros.value, updated)
    }

    fun clearChain() {
        _chain.value = emptyList()
        persistBothAsync(_macros.value, emptyList())
    }

    private fun renumber(list: List<PcMacroWorkflow>): List<PcMacroWorkflow> {
        return list.mapIndexed { idx, wf ->
            wf.copy(sequenceNumber = idx + 1)
        }
    }

    private fun persistBothAsync(macrosList: List<PcMacroWorkflow>, chainList: List<PcMacroChainItem>) {
        ioScope.launch {
            ioMutex.withLock {
                val root = JSONObject()
                    .put("schema", 2)
                    .put("macros", macrosToJsonArray(macrosList))
                    .put("chain", chainToJsonArray(chainList))
                writeAtomically(root.toString())
            }
        }
    }

    private fun loadFromDiskSync() {
        if (!storeFile.exists()) return
        try {
            val raw = storeFile.readText().trim()
            if (raw.isBlank()) return
            if (raw.startsWith("[")) {
                val parsed = renumber(parseMacrosArray(JSONArray(raw)))
                _macros.value = parsed
                _chain.value = emptyList()
            } else {
                val root = JSONObject(raw)
                val parsedMacros = renumber(parseMacrosArray(root.optJSONArray("macros") ?: JSONArray()))
                val validIds = parsedMacros.map { it.id }.toSet()
                val parsedChain = parseChainArray(root.optJSONArray("chain") ?: JSONArray())
                    .filter { it.macroId in validIds }
                _macros.value = parsedMacros
                _chain.value = parsedChain
            }
        } catch (_: Exception) {
        }
    }

    private fun macrosToJsonArray(list: List<PcMacroWorkflow>): JSONArray {
        val arr = JSONArray()
        list.forEach { wf ->
            val stepsArr = JSONArray()
            wf.steps.forEach { st ->
                stepsArr.put(
                    JSONObject()
                        .put("id", st.id)
                        .put("type", st.type.name)
                        .put("dx", st.dx)
                        .put("dy", st.dy)
                        .put("wheel", st.wheel)
                        .put("arg", st.arg)
                        .put("pressEnter", st.pressEnter)
                        .put("delayAfterMs", st.delayAfterMs)
                )
            }
            arr.put(
                JSONObject()
                    .put("id", wf.id)
                    .put("sequenceNumber", wf.sequenceNumber)
                    .put("name", wf.name)
                    .put("defaultClickDelayMs", wf.defaultClickDelayMs)
                    .put("runCount", wf.runCount)
                    .put("createdAtMs", wf.createdAtMs)
                    .put("steps", stepsArr)
            )
        }
        return arr
    }

    private fun chainToJsonArray(list: List<PcMacroChainItem>): JSONArray {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject()
                    .put("entryId", item.entryId)
                    .put("macroId", item.macroId)
                    .put("delayAfterMs", item.delayAfterMs)
            )
        }
        return arr
    }

    private fun parseMacrosArray(arr: JSONArray): List<PcMacroWorkflow> {
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val stepsArr = obj.optJSONArray("steps") ?: JSONArray()
                val steps = buildList {
                    for (j in 0 until stepsArr.length()) {
                        val sObj = stepsArr.optJSONObject(j) ?: continue
                        val typeName = sObj.optString("type", "")
                        val type = runCatching { PcMacroStepType.valueOf(typeName) }.getOrNull() ?: continue
                        add(
                            PcMacroStep(
                                id = sObj.optString("id", UUID.randomUUID().toString()),
                                type = type,
                                dx = sObj.optInt("dx", 0),
                                dy = sObj.optInt("dy", 0),
                                wheel = sObj.optInt("wheel", 0),
                                arg = sObj.optString("arg", ""),
                                pressEnter = sObj.optBoolean("pressEnter", false),
                                delayAfterMs = sObj.optLong("delayAfterMs", 1000L).coerceIn(30L, 60000L)
                            )
                        )
                    }
                }
                add(
                    PcMacroWorkflow(
                        id = obj.optString("id", "pcm_$i"),
                        sequenceNumber = obj.optInt("sequenceNumber", i + 1),
                        name = obj.optString("name", "Workflow ${i + 1}"),
                        steps = steps,
                        defaultClickDelayMs = obj.optLong("defaultClickDelayMs", 1000L).coerceIn(100L, 60000L),
                        runCount = obj.optLong("runCount", 0L),
                        createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun parseChainArray(arr: JSONArray): List<PcMacroChainItem> {
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val macroId = obj.optString("macroId", "")
                if (macroId.isBlank()) continue
                add(
                    PcMacroChainItem(
                        entryId = obj.optString("entryId", "ch_$i"),
                        macroId = macroId,
                        delayAfterMs = obj.optLong("delayAfterMs", 2000L).coerceIn(0L, 300_000L)
                    )
                )
            }
        }
    }

    private fun writeAtomically(text: String) {
        try {
            val tmp = File(storeFile.parentFile, "${storeFile.name}.tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(storeFile)) {
                storeFile.writeText(text)
                tempCleanup(tmp)
            }
        } catch (_: Exception) {
        }
    }

    private fun tempCleanup(tmp: File) {
        try {
            if (tmp.exists()) tmp.delete()
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val FILE_NAME = "myra_pc_macros.json"

        @Volatile
        private var instance: PcMacroStore? = null

        fun getInstance(context: Context): PcMacroStore {
            return instance ?: synchronized(this) {
                instance ?: PcMacroStore(context.applicationContext).also { instance = it }
            }
        }
    }
}
