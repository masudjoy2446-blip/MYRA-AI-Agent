package com.example.service

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class MyraSceneItem(
    val id: String,
    val name: String,
    val tvBrandId: String = "universal_tv",
    val tvAction: String = "",
    val acBrandId: String = "gree_walton",
    val acAction: String = "",
    val acTempC: Int = 24,
    val fanAction: String = "",
    val rgbAction: String = "",
    val phoneVolumePercent: Int? = null,
    val readNotifications: Boolean = false,
    val builtIn: Boolean = false
)

class MyraSceneEngine private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _scenes = MutableStateFlow(loadScenes())
    val scenes: StateFlow<List<MyraSceneItem>> = _scenes.asStateFlow()

    fun refreshScenes() {
        _scenes.value = loadScenes()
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
    ): Pair<Boolean, String> {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return false to "Enter a scene name first."
        val item = MyraSceneItem(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            name = cleanName,
            tvAction = tvAction.trim(),
            acAction = acAction.trim(),
            acTempC = acTempC.coerceIn(16, 30),
            fanAction = fanAction.trim(),
            rgbAction = rgbAction.trim(),
            phoneVolumePercent = phoneVolumePercent?.coerceIn(0, 100),
            readNotifications = readNotifications,
            builtIn = false
        )
        val customOnly = loadCustomScenes().toMutableList()
        customOnly.add(0, item)
        persistCustomScenes(customOnly)
        _scenes.value = builtInScenes() + customOnly
        return true to "Saved Scene '$cleanName'!"
    }

    fun deleteScene(sceneId: String) {
        val updated = loadCustomScenes().filterNot { it.id == sceneId }
        persistCustomScenes(updated)
        _scenes.value = builtInScenes() + updated
    }

    fun findMatchingScene(query: String): MyraSceneItem? {
        val lower = query.trim().lowercase()
        if (lower.isBlank()) return null
        return _scenes.value.firstOrNull { scene ->
            scene.id.equals(lower, ignoreCase = true) ||
                scene.name.lowercase().contains(lower) ||
                lower.contains(scene.name.lowercase())
        }
    }

    fun runScene(sceneIdOrName: String): String {
        val scene = findMatchingScene(sceneIdOrName)
            ?: return "Scene '$sceneIdOrName' not found."

        val ir = IrRemoteEngine.getInstance(appContext)
        val system = SystemControlEngine(appContext)
        val results = mutableListOf<String>()

        if (scene.tvAction.isNotBlank()) {
            val r = ir.sendButtonCommand(IrApplianceCategory.TV, scene.tvBrandId, scene.tvAction)
            results.add(if (r.success) "TV ${scene.tvAction}" else "TV skipped (no IR/relay)")
        }

        if (scene.acAction.isNotBlank()) {
            val acOn = !scene.acAction.equals("off", ignoreCase = true)
            val r = ir.sendAcState(
                brandId = scene.acBrandId,
                powerOn = acOn,
                tempC = scene.acTempC,
                mode = "Cool",
                fanSpeed = if (scene.id == "sleep_mode") "Low" else "Auto",
                swing = scene.id != "sleep_mode",
                sleep = scene.id == "sleep_mode",
                eco = scene.id == "sleep_mode"
            )
            val acDesc = if (acOn) "AC ${scene.acTempC}°C" else "AC OFF"
            results.add(if (r.success) acDesc else "AC skipped")
        }

        if (scene.fanAction.isNotBlank()) {
            val r = ir.sendButtonCommand(IrApplianceCategory.FAN, "universal_fan", scene.fanAction)
            if (r.success) results.add("Fan ${scene.fanAction}")
        }

        if (scene.rgbAction.isNotBlank()) {
            val r = ir.sendButtonCommand(IrApplianceCategory.RGB_LIGHT, "rgb_24key", scene.rgbAction)
            if (r.success) results.add("Light ${scene.rgbAction}")
        }

        scene.phoneVolumePercent?.let { vol ->
            system.setMediaVolumePercent(vol)
            results.add("Phone Vol $vol%")
        }

        if (scene.readNotifications) {
            val summary = MyraNotificationListenerService.buildSummaryForSpeech(isBengali = false)
            results.add(summary)
        }

        val detail = if (results.isEmpty()) "Ready" else results.joinToString(" • ")
        return "Scene '${scene.name}' executed: $detail"
    }

    private fun loadScenes(): List<MyraSceneItem> = builtInScenes() + loadCustomScenes()

    private fun loadCustomScenes(): List<MyraSceneItem> {
        val raw = prefs.getString(KEY_CUSTOM_SCENES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<MyraSceneItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { continue }
                val name = obj.optString("name").ifBlank { continue }
                out.add(
                    MyraSceneItem(
                        id = id,
                        name = name,
                        tvBrandId = obj.optString("tvBrandId", "universal_tv"),
                        tvAction = obj.optString("tvAction", ""),
                        acBrandId = obj.optString("acBrandId", "gree_walton"),
                        acAction = obj.optString("acAction", ""),
                        acTempC = obj.optInt("acTempC", 24),
                        fanAction = obj.optString("fanAction", ""),
                        rgbAction = obj.optString("rgbAction", ""),
                        phoneVolumePercent = if (obj.has("vol")) obj.optInt("vol") else null,
                        readNotifications = obj.optBoolean("readNotif", false),
                        builtIn = false
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun persistCustomScenes(list: List<MyraSceneItem>) {
        val arr = JSONArray()
        list.forEach { s ->
            val obj = JSONObject()
                .put("id", s.id)
                .put("name", s.name)
                .put("tvBrandId", s.tvBrandId)
                .put("tvAction", s.tvAction)
                .put("acBrandId", s.acBrandId)
                .put("acAction", s.acAction)
                .put("acTempC", s.acTempC)
                .put("fanAction", s.fanAction)
                .put("rgbAction", s.rgbAction)
                .put("readNotif", s.readNotifications)
            s.phoneVolumePercent?.let { obj.put("vol", it) }
            arr.put(obj)
        }
        prefs.edit().putString(KEY_CUSTOM_SCENES, arr.toString()).apply()
    }

    private fun builtInScenes(): List<MyraSceneItem> = listOf(
        MyraSceneItem(
            id = "sleep_mode",
            name = "Sleep Mode (ঘুমানোর মোড)",
            tvAction = "power",
            acAction = "on",
            acTempC = 26,
            fanAction = "speed_2",
            rgbAction = "off",
            phoneVolumePercent = 20,
            builtIn = true
        ),
        MyraSceneItem(
            id = "movie_mode",
            name = "Movie Mode (মুভি মোড)",
            tvAction = "power",
            acAction = "on",
            acTempC = 23,
            rgbAction = "purple",
            phoneVolumePercent = 0,
            builtIn = true
        ),
        MyraSceneItem(
            id = "morning_mode",
            name = "Morning Wake (সকালের মোড)",
            acAction = "off",
            fanAction = "speed_3",
            rgbAction = "white",
            phoneVolumePercent = 75,
            readNotifications = true,
            builtIn = true
        ),
        MyraSceneItem(
            id = "work_mode",
            name = "Focus / Work Mode",
            acAction = "on",
            acTempC = 24,
            fanAction = "speed_2",
            rgbAction = "warm",
            phoneVolumePercent = 30,
            builtIn = true
        )
    )

    companion object {
        private const val PREFS_NAME = "myra_scenes_prefs"
        private const val KEY_CUSTOM_SCENES = "custom_scenes_json"

        @Volatile
        private var INSTANCE: MyraSceneEngine? = null

        fun getInstance(context: Context): MyraSceneEngine {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: MyraSceneEngine(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
