package com.example.service

import android.content.Context
import android.hardware.ConsumerIrManager
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class IrApplianceCategory(val label: String, val bengaliLabel: String) {
    TV("TV", "টিভি"),
    AC("AC", "এসি"),
    FAN("Fan", "ফ্যান"),
    STB_AUDIO("STB / Audio", "সেট-টপ বক্স / সাউন্ড"),
    RGB_LIGHT("RGB Light", "RGB লাইট"),
    PROJECTOR("Projector", "প্রজেক্টর"),
    CAMERA("Camera", "ক্যামেরা"),
    CUSTOM("Custom", "কাস্টম")
}

data class IrBrandProfile(
    val id: String,
    val name: String,
    val category: IrApplianceCategory
)

data class SavedCustomIrButton(
    val id: String,
    val name: String,
    val addressHex: String,
    val commandHex: String,
    val frequencyHz: Int = 38000,
    val mode: String = "NEC",
    val rawPayload: String = ""
)

data class IrScanCandidate(
    val brandId: String,
    val brandName: String,
    val codeSet: Int
)

data class IrTransmitResult(
    val success: Boolean,
    val message: String,
    val forwardedOverBluetooth: Boolean = false,
    val forwardedOverWifi: Boolean = false,
    val forwardedOverHid: Boolean = false
)

class IrRemoteEngine private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val irManager: ConsumerIrManager? =
        appContext.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun hasIrEmitter(): Boolean {
        return try {
            irManager?.hasIrEmitter() == true
        } catch (_: Exception) {
            false
        }
    }

    fun supportedFrequencySummary(): String {
        val mgr = irManager ?: return "No IR service on this device"
        if (!hasIrEmitter()) return "No physical IR Blaster LED on this phone"
        return try {
            val ranges = mgr.carrierFrequencies
            if (ranges.isNullOrEmpty()) {
                "IR Blaster Ready (38 kHz)"
            } else {
                val minKhz = ranges.minOf { it.minFrequency } / 1000
                val maxKhz = ranges.maxOf { it.maxFrequency } / 1000
                "IR Blaster Ready ($minKhz–$maxKhz kHz)"
            }
        } catch (_: Exception) {
            "IR Blaster Ready"
        }
    }

    fun transmitPattern(frequencyHz: Int, patternUs: IntArray, label: String): IrTransmitResult {
        val mgr = irManager
        if (mgr == null || !hasIrEmitter()) {
            return IrTransmitResult(
                success = false,
                message = "No physical IR Blaster LED on this phone. Connect an IR-equipped 2nd phone via Phone Link (Wi-Fi/BT), or pair a Smart TV via BT Remote."
            )
        }
        val cleanPattern = sanitizePattern(patternUs)
        if (cleanPattern.size < 2) {
            return IrTransmitResult(
                success = false,
                message = "Invalid IR pulse pattern for $label"
            )
        }
        return try {
            val chosenFreq = pickNearestSupportedFreq(mgr, frequencyHz)
            mgr.transmit(chosenFreq, cleanPattern)
            IrTransmitResult(
                success = true,
                message = "Sent IR signal: $label (${chosenFreq / 1000} kHz)"
            )
        } catch (e: Exception) {
            IrTransmitResult(
                success = false,
                message = "IR transmit error: ${e.localizedMessage ?: "Unsupported signal"}"
            )
        }
    }

    private fun sanitizePattern(patternUs: IntArray): IntArray {
        val cleaned = IntArray(patternUs.size)
        for (i in patternUs.indices) {
            cleaned[i] = patternUs[i].coerceIn(100, 100_000)
        }
        return cleaned
    }

    private fun pickNearestSupportedFreq(mgr: ConsumerIrManager, desired: Int): Int {
        return try {
            val ranges = mgr.carrierFrequencies
            if (ranges.isNullOrEmpty()) return desired
            if (ranges.any { desired in it.minFrequency..it.maxFrequency }) return desired
            ranges.minByOrNull { r ->
                when {
                    desired < r.minFrequency -> r.minFrequency - desired
                    desired > r.maxFrequency -> desired - r.maxFrequency
                    else -> 0
                }
            }?.let { desired.coerceIn(it.minFrequency, it.maxFrequency) } ?: desired
        } catch (_: Exception) {
            desired
        }
    }

    // --- Saved Custom IR Buttons ---

    fun getSavedCustomButtons(): List<SavedCustomIrButton> {
        val raw = prefs.getString(KEY_CUSTOM_BUTTONS, null) ?: return defaultCustomPresets()
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<SavedCustomIrButton>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { UUID.randomUUID().toString() }
                val name = obj.optString("name").trim()
                val addr = obj.optString("addr").trim()
                val cmd = obj.optString("cmd").trim()
                val freq = obj.optInt("freq", 38000).coerceIn(30000, 56000)
                val mode = obj.optString("mode", "NEC").ifBlank { "NEC" }.uppercase()
                val rawPayload = obj.optString("rawPayload", "").trim()
                val validNec = mode == "NEC" && addr.isNotBlank() && cmd.isNotBlank()
                val validRaw = (mode == "PRONTO" || mode == "RAW") && rawPayload.isNotBlank()
                if (name.isNotBlank() && (validNec || validRaw)) {
                    list.add(SavedCustomIrButton(id, name, addr, cmd, freq, mode, rawPayload))
                }
            }
            list
        } catch (_: Exception) {
            defaultCustomPresets()
        }
    }

    fun saveCustomButton(
        name: String,
        addressHex: String,
        commandHex: String,
        frequencyHz: Int = 38000,
        mode: String = "NEC",
        rawPayload: String = ""
    ): Pair<Boolean, String> {
        val cleanName = name.trim()
        val cleanMode = mode.trim().uppercase().ifBlank { "NEC" }
        val cleanRaw = rawPayload.trim()
        val cleanAddr = addressHex.trim().removePrefix("0x").removePrefix("0X").uppercase()
        val cleanCmd = commandHex.trim().removePrefix("0x").removePrefix("0X").uppercase()
        var resolvedFreq = frequencyHz.coerceIn(30000, 56000)

        if (cleanName.isBlank()) return false to "Enter a button name first."

        when (cleanMode) {
            "PRONTO" -> {
                val parsed = parseProntoHex(cleanRaw)
                    ?: return false to "Invalid Pronto Hex format (must start with 0000 hex words)."
                resolvedFreq = parsed.first.coerceIn(30000, 56000)
            }
            "RAW" -> {
                if (parseRawTiming(cleanRaw) == null) {
                    return false to "Invalid Raw timings (enter comma-separated microseconds, e.g. 9000, 4500, 560...)."
                }
            }
            else -> {
                if (cleanAddr.toIntOrNull(16) == null) return false to "Invalid hex address (e.g. 00FF)."
                if (cleanCmd.toIntOrNull(16) == null) return false to "Invalid hex command (e.g. 12ED)."
            }
        }

        val current = getSavedCustomButtons().toMutableList()
        current.add(
            0,
            SavedCustomIrButton(
                id = UUID.randomUUID().toString(),
                name = cleanName,
                addressHex = if (cleanMode == "NEC") cleanAddr else "",
                commandHex = if (cleanMode == "NEC") cleanCmd else "",
                frequencyHz = resolvedFreq,
                mode = cleanMode,
                rawPayload = if (cleanMode == "NEC") "" else cleanRaw
            )
        )
        persistCustomButtons(current)
        return true to "Saved custom IR button '$cleanName'."
    }

    fun deleteCustomButton(id: String) {
        val updated = getSavedCustomButtons().filterNot { it.id == id }
        persistCustomButtons(updated)
    }

    private fun persistCustomButtons(list: List<SavedCustomIrButton>) {
        val arr = JSONArray()
        list.forEach { btn ->
            arr.put(
                JSONObject()
                    .put("id", btn.id)
                    .put("name", btn.name)
                    .put("addr", btn.addressHex)
                    .put("cmd", btn.commandHex)
                    .put("freq", btn.frequencyHz)
                    .put("mode", btn.mode)
                    .put("rawPayload", btn.rawPayload)
            )
        }
        prefs.edit().putString(KEY_CUSTOM_BUTTONS, arr.toString()).apply()
    }

    private fun defaultCustomPresets(): List<SavedCustomIrButton> = listOf(
        SavedCustomIrButton("preset_power_nec", "Generic Power (00FF:12ED)", "00FF", "12ED", 38000),
        SavedCustomIrButton("preset_rgb_on", "LED Strip ON (00FF:03FC)", "00FF", "03FC", 38000),
        SavedCustomIrButton("preset_rgb_off", "LED Strip OFF (00FF:02FD)", "00FF", "02FD", 38000)
    )

    // --- Preferred Matched Brand Persistence per Category ---

    fun savePreferredProfile(category: IrApplianceCategory, brandId: String, codeSet: Int) {
        prefs.edit()
            .putString("$KEY_PREFERRED_BRAND_PREFIX${category.name}", brandId)
            .putInt("$KEY_PREFERRED_CODESET_PREFIX${category.name}", codeSet.coerceIn(1, 3))
            .apply()
    }

    fun getPreferredProfile(category: IrApplianceCategory): Pair<String, Int>? {
        val brandId = prefs.getString("$KEY_PREFERRED_BRAND_PREFIX${category.name}", null)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: return null
        val exists = BRAND_PROFILES.any { it.category == category && it.id == brandId }
        if (!exists) return null
        val codeSet = prefs.getInt("$KEY_PREFERRED_CODESET_PREFIX${category.name}", 1).coerceIn(1, 3)
        return brandId to codeSet
    }

    // --- Main Button Dispatcher (Local IR -> Wi-Fi Peer -> Bluetooth Peer -> BT HID Smart TV) ---

    fun getAutoScanCandidates(category: IrApplianceCategory): List<IrScanCandidate> {
        val brands = BRAND_PROFILES.filter { it.category == category }
        val candidates = ArrayList<IrScanCandidate>(brands.size * 3)
        for (b in brands) {
            for (cs in 1..3) {
                candidates.add(IrScanCandidate(brandId = b.id, brandName = b.name, codeSet = cs))
            }
        }
        return candidates
    }

    fun sendButtonCommand(
        category: IrApplianceCategory,
        brandId: String,
        action: String,
        codeSet: Int = 1,
        allowRelay: Boolean = true
    ): IrTransmitResult {
        val wifi = WifiLanRemoteController.getInstance(appContext)
        if (allowRelay && category == IrApplianceCategory.TV && wifi.linkState.value == WifiLinkState.CONNECTED_SMART_TV) {
            val (ok, msg) = wifi.sendSmartTvKey(action)
            if (ok) {
                return IrTransmitResult(
                    success = true,
                    message = msg,
                    forwardedOverWifi = true
                )
            }
        }

        val resolvedCodeSet = codeSet.coerceIn(1, 3)
        val (freq, pattern, desc) = buildButtonSignal(category, brandId, action, resolvedCodeSet)
            ?: return IrTransmitResult(false, "Unknown IR command '$action' for $brandId")

        val localResult = transmitPattern(freq, pattern, "$desc [Code #$resolvedCodeSet]")
        if (localResult.success) return localResult

        if (!allowRelay) return localResult

        // Relay 1: Wi-Fi LAN 2nd Phone
        val wifiLinked = wifi.linkState.value == WifiLinkState.CONNECTED_CONTROLLER ||
            wifi.linkState.value == WifiLinkState.CONNECTED_RECEIVER
        if (wifiLinked && wifi.sendIrCommand(category.name, brandId, action, resolvedCodeSet)) {
            return IrTransmitResult(
                success = true,
                message = "Relayed '$desc' to connected 2nd phone over Wi-Fi!",
                forwardedOverWifi = true
            )
        }

        // Relay 2: Bluetooth Peer 2nd Phone
        val peer = BluetoothPeerController.getInstance(appContext)
        val btLinked = peer.linkState.value == PeerLinkState.CONNECTED_CONTROLLER ||
            peer.linkState.value == PeerLinkState.CONNECTED_RECEIVER
        if (btLinked && peer.sendIrCommand(category.name, brandId, action, resolvedCodeSet)) {
            return IrTransmitResult(
                success = true,
                message = "Relayed '$desc' to connected 2nd phone over Bluetooth!",
                forwardedOverBluetooth = true
            )
        }

        // Relay 3: Bluetooth HID for Smart TV / Audio / Projector navigation & media
        if (category == IrApplianceCategory.TV || category == IrApplianceCategory.STB_AUDIO || category == IrApplianceCategory.PROJECTOR) {
            val hidResult = tryForwardViaBluetoothHid(action)
            if (hidResult != null) return hidResult
        }

        return localResult
    }

    private fun tryForwardViaBluetoothHid(action: String): IrTransmitResult? {
        val hid = PcHidController.getInstance(appContext)
        if (!hid.state.value.isReadyToSend) return null
        val mappedConsumer = when (action) {
            "vol_up" -> "vol_up"
            "vol_down" -> "vol_down"
            "mute" -> "mute"
            "play_pause", "play", "pause" -> "play_pause"
            "next_track" -> "next"
            "prev_track" -> "prev"
            "home" -> "home"
            "back", "exit" -> "back"
            "power" -> "power"
            else -> null
        }
        if (mappedConsumer != null) {
            val note = hid.sendConsumerCommand(mappedConsumer)
            return IrTransmitResult(
                success = true,
                message = "No IR LED — sent '$action' over Bluetooth HID ($note)",
                forwardedOverHid = true
            )
        }
        val mappedDpad = when (action) {
            "up", "down", "left", "right", "ok", "menu" -> action
            else -> null
        }
        if (mappedDpad != null) {
            val note = hid.sendRemoteDpad(mappedDpad)
            return IrTransmitResult(
                success = true,
                message = "No IR LED — sent '$action' over Bluetooth HID ($note)",
                forwardedOverHid = true
            )
        }
        if (action.length == 1 && action[0].isDigit()) {
            val note = hid.typeText(action, pressEnterAfter = false)
            return IrTransmitResult(
                success = true,
                message = "No IR LED — typed '$action' over Bluetooth HID ($note)",
                forwardedOverHid = true
            )
        }
        return null
    }

    fun sendAcState(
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
        timerHours: Int = 0,
        allowRelay: Boolean = true
    ): IrTransmitResult {
        val resolvedCodeSet = codeSet.coerceIn(1, 3)
        val clampedTemp = tempC.coerceIn(16, 30)
        val pattern = encodeAcFrame(
            brandId = brandId,
            powerOn = powerOn,
            tempC = clampedTemp,
            mode = mode,
            fanSpeed = fanSpeed,
            swing = swing,
            codeSet = resolvedCodeSet,
            turbo = turbo,
            sleep = sleep,
            eco = eco,
            lightDisplay = lightDisplay,
            timerHours = timerHours
        )
        val extras = buildList {
            if (swing) add("Swing")
            if (turbo) add("Turbo")
            if (sleep) add("Sleep")
            if (eco) add("Eco")
            if (timerHours > 0) add("Timer ${timerHours}h")
        }.joinToString(", ")
        val desc = if (powerOn) {
            val suffix = if (extras.isNotBlank()) " • $extras" else ""
            "$brandId AC ON • ${clampedTemp}°C • $mode • Fan $fanSpeed$suffix [Code #$resolvedCodeSet]"
        } else {
            "$brandId AC OFF [Code #$resolvedCodeSet]"
        }

        val localResult = transmitPattern(38000, pattern, desc)
        if (localResult.success) return localResult
        if (!allowRelay) return localResult

        val wifi = WifiLanRemoteController.getInstance(appContext)
        val wifiLinked = wifi.linkState.value == WifiLinkState.CONNECTED_CONTROLLER ||
            wifi.linkState.value == WifiLinkState.CONNECTED_RECEIVER
        if (wifiLinked && wifi.sendAcIrCommand(
                brandId, powerOn, clampedTemp, mode, fanSpeed, swing,
                resolvedCodeSet, turbo, sleep, eco, lightDisplay, timerHours
            )
        ) {
            return IrTransmitResult(
                success = true,
                message = "Relayed '$desc' to connected 2nd phone over Wi-Fi!",
                forwardedOverWifi = true
            )
        }

        val peer = BluetoothPeerController.getInstance(appContext)
        val btLinked = peer.linkState.value == PeerLinkState.CONNECTED_CONTROLLER ||
            peer.linkState.value == PeerLinkState.CONNECTED_RECEIVER
        if (btLinked && peer.sendAcIrCommand(
                brandId, powerOn, clampedTemp, mode, fanSpeed, swing,
                resolvedCodeSet, turbo, sleep, eco, lightDisplay, timerHours
            )
        ) {
            return IrTransmitResult(
                success = true,
                message = "Relayed '$desc' to connected 2nd phone over Bluetooth!",
                forwardedOverBluetooth = true
            )
        }
        return localResult
    }

    fun sendCustomNecHex(
        addressHex: String,
        commandHex: String,
        frequencyHz: Int = 38000,
        allowRelay: Boolean = true
    ): IrTransmitResult {
        val cleanAddr = addressHex.trim().removePrefix("0x").removePrefix("0X")
        val cleanCmd = commandHex.trim().removePrefix("0x").removePrefix("0X")
        val addr = cleanAddr.toIntOrNull(16)
            ?: return IrTransmitResult(false, "Invalid hex address (example: 00FF or 20DF).")
        val cmd = cleanCmd.toIntOrNull(16)
            ?: return IrTransmitResult(false, "Invalid hex command (example: 10EF or 45BA).")

        val pattern = if (addr <= 0xFF && cmd <= 0xFF) {
            encodeNec8(addr, cmd)
        } else {
            encodeNec16(addr, cmd)
        }
        val label = "Custom NEC 0x${addr.toString(16).uppercase()}:0x${cmd.toString(16).uppercase()}"
        val localResult = transmitPattern(frequencyHz.coerceIn(30000, 56000), pattern, label)
        if (localResult.success) return localResult
        if (!allowRelay) return localResult

        val wifi = WifiLanRemoteController.getInstance(appContext)
        val wifiLinked = wifi.linkState.value == WifiLinkState.CONNECTED_CONTROLLER ||
            wifi.linkState.value == WifiLinkState.CONNECTED_RECEIVER
        if (wifiLinked && wifi.sendCustomIrHex(cleanAddr, cleanCmd, frequencyHz)) {
            return IrTransmitResult(
                success = true,
                message = "Relayed '$label' over Wi-Fi!",
                forwardedOverWifi = true
            )
        }

        val peer = BluetoothPeerController.getInstance(appContext)
        val btLinked = peer.linkState.value == PeerLinkState.CONNECTED_CONTROLLER ||
            peer.linkState.value == PeerLinkState.CONNECTED_RECEIVER
        if (btLinked && peer.sendCustomIrHex(cleanAddr, cleanCmd, frequencyHz)) {
            return IrTransmitResult(
                success = true,
                message = "Relayed '$label' over Bluetooth!",
                forwardedOverBluetooth = true
            )
        }

        return localResult
    }

    fun sendCustomButtonPattern(
        mode: String,
        addressHex: String,
        commandHex: String,
        rawPayload: String,
        frequencyHz: Int = 38000,
        label: String = "Custom IR",
        allowRelay: Boolean = true
    ): IrTransmitResult {
        return when (mode.trim().uppercase()) {
            "PRONTO" -> {
                val parsed = parseProntoHex(rawPayload)
                    ?: return IrTransmitResult(false, "Invalid Pronto Hex code (expected '0000 ...').")
                val (freq, pattern) = parsed
                sendRawOrProntoPattern(freq, pattern, "$label (Pronto)", allowRelay)
            }
            "RAW" -> {
                val pattern = parseRawTiming(rawPayload)
                    ?: return IrTransmitResult(false, "Invalid Raw microsecond timings (e.g. 9000, 4500, 560...).")
                sendRawOrProntoPattern(frequencyHz.coerceIn(30000, 56000), pattern, "$label (Raw)", allowRelay)
            }
            else -> sendCustomNecHex(addressHex, commandHex, frequencyHz, allowRelay)
        }
    }

    private fun sendRawOrProntoPattern(
        frequencyHz: Int,
        pattern: IntArray,
        label: String,
        allowRelay: Boolean
    ): IrTransmitResult {
        val localResult = transmitPattern(frequencyHz, pattern, label)
        if (localResult.success || !allowRelay) return localResult

        val wifi = WifiLanRemoteController.getInstance(appContext)
        val wifiLinked = wifi.linkState.value == WifiLinkState.CONNECTED_CONTROLLER ||
            wifi.linkState.value == WifiLinkState.CONNECTED_RECEIVER
        if (wifiLinked && wifi.sendRawIrPattern(frequencyHz, pattern.joinToString(","), label)) {
            return IrTransmitResult(
                success = true,
                message = "Relayed '$label' over Wi-Fi!",
                forwardedOverWifi = true
            )
        }
        return localResult
    }

    fun parseProntoHex(prontoHex: String): Pair<Int, IntArray>? {
        val words = prontoHex
            .trim()
            .split(Regex("[\\s,;]+"))
            .filter { it.isNotBlank() }
            .mapNotNull { token -> token.removePrefix("0x").removePrefix("0X").toIntOrNull(16) }
        if (words.size < 6 || words[0] != 0) return null

        val freqWord = words[1].coerceAtLeast(1)
        val freqHz = (1_000_000.0 / (freqWord * 0.241246)).toInt().coerceIn(30000, 56000)
        val periodUs = 1_000_000.0 / freqHz
        val seq1Pairs = words[2].coerceAtLeast(0)
        val seq2Pairs = words[3].coerceAtLeast(0)
        val totalValues = (seq1Pairs + seq2Pairs) * 2
        val data = words.drop(4)
        if (data.size < 2) return null

        val count = minOf(data.size, totalValues.coerceAtLeast(2))
        val out = IntArray(count)
        for (i in 0 until count) {
            out[i] = (data[i] * periodUs).toInt().coerceIn(100, 100_000)
        }
        return freqHz to out
    }

    fun parseRawTiming(rawInput: String): IntArray? {
        val numbers = Regex("\\d+")
            .findAll(rawInput)
            .mapNotNull { it.value.toIntOrNull() }
            .filter { it >= 50 }
            .map { it.coerceIn(100, 100_000) }
            .toList()
        if (numbers.size < 2) return null
        return numbers.toIntArray()
    }

    // --- Signal Builder Routing ---

    private fun buildButtonSignal(
        category: IrApplianceCategory,
        brandId: String,
        action: String,
        codeSet: Int
    ): Triple<Int, IntArray, String>? {
        return when (category) {
            IrApplianceCategory.TV -> buildTvSignal(brandId, action, codeSet)
            IrApplianceCategory.FAN -> buildFanSignal(brandId, action, codeSet)
            IrApplianceCategory.STB_AUDIO -> buildStbAudioSignal(brandId, action, codeSet)
            IrApplianceCategory.RGB_LIGHT -> buildRgbLightSignal(brandId, action, codeSet)
            IrApplianceCategory.PROJECTOR -> buildProjectorSignal(brandId, action, codeSet)
            IrApplianceCategory.CAMERA -> buildCameraSignal(brandId, action, codeSet)
            IrApplianceCategory.AC -> {
                val powerOn = action != "power_off"
                val temp = when (action) {
                    "temp_up" -> 25
                    "temp_down" -> 22
                    else -> 24
                }
                Triple(
                    38000,
                    encodeAcFrame(brandId, powerOn, temp, "Cool", "Auto", false, codeSet),
                    "$brandId AC $action"
                )
            }
            IrApplianceCategory.CUSTOM -> null
        }
    }

    // --- 1. TV Signals (Standard + Digits + Media + Color Keys + Code Sets 1..3) ---

    private fun buildTvSignal(brandId: String, action: String, codeSet: Int): Triple<Int, IntArray, String>? {
        val label = "$brandId TV ${action.replace('_', ' ').uppercase()}"
        return when (brandId) {
            "samsung" -> {
                val cmd = when (action) {
                    "power" -> if (codeSet == 2) 0x99 else 0x02
                    "mute" -> 0x0F
                    "vol_up" -> 0x07
                    "vol_down" -> 0x0B
                    "ch_up" -> 0x12
                    "ch_down" -> 0x10
                    "source" -> 0x01
                    "menu" -> 0x1A
                    "home" -> 0x79
                    "up" -> 0x60
                    "down" -> 0x61
                    "left" -> 0x65
                    "right" -> 0x62
                    "ok" -> 0x68
                    "back" -> 0x58
                    "exit" -> 0x2D
                    "info" -> 0x1F
                    "guide" -> 0x4F
                    "prev_ch" -> 0x13
                    "sleep" -> 0x03
                    "aspect" -> 0x3E
                    "0" -> 0x11
                    "1" -> 0x04
                    "2" -> 0x05
                    "3" -> 0x06
                    "4" -> 0x08
                    "5" -> 0x09
                    "6" -> 0x0A
                    "7" -> 0x0C
                    "8" -> 0x0D
                    "9" -> 0x0E
                    "play" -> 0x47
                    "pause" -> 0x4A
                    "stop" -> 0x46
                    "rewind" -> 0x45
                    "fast_forward" -> 0x48
                    "red" -> 0x6C
                    "green" -> 0x14
                    "yellow" -> 0x15
                    "blue" -> 0x16
                    else -> return null
                }
                val pattern = when (codeSet) {
                    3 -> encodeNec8(0x07, cmd)
                    else -> encodeSamsung32(0x0707, cmd)
                }
                Triple(38000, pattern, label)
            }

            "lg" -> {
                val cmd = when (action) {
                    "power" -> 0x08
                    "mute" -> 0x09
                    "vol_up" -> 0x02
                    "vol_down" -> 0x03
                    "ch_up" -> 0x00
                    "ch_down" -> 0x01
                    "source" -> 0x0B
                    "menu" -> 0x43
                    "home" -> if (codeSet == 2) 0x3E else 0x7C
                    "up" -> 0x40
                    "down" -> 0x41
                    "left" -> 0x07
                    "right" -> 0x06
                    "ok" -> 0x44
                    "back" -> 0x28
                    "exit" -> 0x5B
                    "info" -> 0xAA
                    "guide" -> 0xAB
                    "prev_ch" -> 0x1A
                    "sleep" -> 0x0E
                    "aspect" -> 0x79
                    "0" -> 0x10
                    "1" -> 0x11
                    "2" -> 0x12
                    "3" -> 0x13
                    "4" -> 0x14
                    "5" -> 0x15
                    "6" -> 0x16
                    "7" -> 0x17
                    "8" -> 0x18
                    "9" -> 0x19
                    "play" -> 0xB0
                    "pause" -> 0xBA
                    "stop" -> 0xB1
                    "rewind" -> 0x8F
                    "fast_forward" -> 0x8E
                    "red" -> 0x72
                    "green" -> 0x71
                    "yellow" -> 0x63
                    "blue" -> 0x61
                    else -> return null
                }
                val addr = when (codeSet) {
                    2 -> 0x20
                    3 -> 0x00
                    else -> 0x04
                }
                Triple(38000, encodeNec8(addr, cmd), label)
            }

            "sony" -> {
                val cmd = when (action) {
                    "power" -> 0x15
                    "mute" -> 0x14
                    "vol_up" -> 0x12
                    "vol_down" -> 0x13
                    "ch_up" -> 0x10
                    "ch_down" -> 0x11
                    "source" -> 0x25
                    "menu" -> 0x60
                    "home" -> 0x60
                    "up" -> 0x74
                    "down" -> 0x75
                    "left" -> 0x34
                    "right" -> 0x33
                    "ok" -> 0x65
                    "back" -> 0x63
                    "exit" -> 0x63
                    "info" -> 0x3A
                    "guide" -> 0x6D
                    "prev_ch" -> 0x3B
                    "sleep" -> 0x36
                    "aspect" -> 0x3D
                    "0" -> 0x09
                    "1" -> 0x00
                    "2" -> 0x01
                    "3" -> 0x02
                    "4" -> 0x03
                    "5" -> 0x04
                    "6" -> 0x05
                    "7" -> 0x06
                    "8" -> 0x07
                    "9" -> 0x08
                    "play" -> 0x1A
                    "pause" -> 0x19
                    "stop" -> 0x18
                    "rewind" -> 0x1B
                    "fast_forward" -> 0x1C
                    "red" -> 0x24
                    "green" -> 0x25
                    "yellow" -> 0x26
                    "blue" -> 0x27
                    else -> return null
                }
                val pattern = when (codeSet) {
                    2 -> encodeSony15(device = 1, command = cmd)
                    3 -> encodeSony12(device = 26, command = cmd)
                    else -> encodeSony12(device = 1, command = cmd)
                }
                Triple(40000, pattern, label)
            }

            "mi_xiaomi" -> {
                val cmd = when (action) {
                    "power" -> 0x0A
                    "mute" -> 0x0E
                    "vol_up" -> 0x0C
                    "vol_down" -> 0x0D
                    "ch_up" -> 0x1E
                    "ch_down" -> 0x1F
                    "source" -> 0x0B
                    "menu" -> 0x1A
                    "home" -> 0x03
                    "up" -> 0x01
                    "down" -> 0x02
                    "left" -> 0x04
                    "right" -> 0x05
                    "ok" -> 0x06
                    "back" -> 0x07
                    "exit" -> 0x08
                    "info" -> 0x0F
                    "guide" -> 0x10
                    "prev_ch" -> 0x11
                    "sleep" -> 0x12
                    "aspect" -> 0x13
                    "0" -> 0x20
                    "1" -> 0x21
                    "2" -> 0x22
                    "3" -> 0x23
                    "4" -> 0x24
                    "5" -> 0x25
                    "6" -> 0x26
                    "7" -> 0x27
                    "8" -> 0x28
                    "9" -> 0x29
                    "play" -> 0x30
                    "pause" -> 0x31
                    "stop" -> 0x32
                    "rewind" -> 0x33
                    "fast_forward" -> 0x34
                    "red" -> 0x35
                    "green" -> 0x36
                    "yellow" -> 0x37
                    "blue" -> 0x38
                    else -> return null
                }
                val addr = when (codeSet) {
                    2 -> 0xDF
                    3 -> 0x40
                    else -> 0x80
                }
                Triple(38000, encodeNec8(addr, cmd), label)
            }

            "hisense_philips", "panasonic_toshiba" -> {
                val baseAddr = when {
                    brandId == "panasonic_toshiba" && codeSet == 1 -> 0x40
                    brandId == "hisense_philips" && codeSet == 1 -> 0x00
                    codeSet == 2 -> 0x04
                    else -> 0x0E
                }
                val cmd = universalNecTvCmd(action, codeSet) ?: return null
                Triple(38000, encodeNec8(baseAddr, cmd), label)
            }

            "walton_vision_alt" -> {
                val (addr, cmd) = when (codeSet) {
                    2 -> 0xDF to when (action) {
                        "power" -> 0x0D
                        "vol_up" -> 0x15
                        "vol_down" -> 0x1C
                        "ch_up" -> 0x1B
                        "ch_down" -> 0x1F
                        "mute" -> 0x09
                        "source" -> 0x0F
                        "menu" -> 0x5B
                        "ok" -> 0x21
                        else -> universalNecTvCmd(action, 2) ?: return null
                    }
                    3 -> 0x00 to when (action) {
                        "power" -> 0x45
                        "vol_up" -> 0x46
                        "vol_down" -> 0x44
                        "ch_up" -> 0x47
                        "ch_down" -> 0x43
                        "mute" -> 0x40
                        else -> universalNecTvCmd(action, 1) ?: return null
                    }
                    else -> 0x04 to when (action) {
                        "power" -> 0x08
                        "vol_up" -> 0x02
                        "vol_down" -> 0x03
                        "ch_up" -> 0x00
                        "ch_down" -> 0x01
                        "mute" -> 0x09
                        "source" -> 0x0B
                        "menu" -> 0x43
                        "ok" -> 0x44
                        "up" -> 0x40
                        "down" -> 0x41
                        "left" -> 0x07
                        "right" -> 0x06
                        else -> universalNecTvCmd(action, 1) ?: return null
                    }
                }
                Triple(38000, encodeNec8(addr, cmd), label)
            }

            "tcl_haier" -> {
                val (addr, cmd) = when (codeSet) {
                    2 -> 0x40 to when (action) {
                        "power" -> 0x48
                        "vol_up" -> 0x02
                        "vol_down" -> 0x03
                        "ch_up" -> 0x00
                        "ch_down" -> 0x01
                        "mute" -> 0x09
                        else -> universalNecTvCmd(action, 2) ?: return null
                    }
                    3 -> 0x20 to when (action) {
                        "power" -> 0x10
                        "vol_up" -> 0x14
                        "vol_down" -> 0x15
                        "ch_up" -> 0x12
                        "ch_down" -> 0x13
                        "mute" -> 0x11
                        else -> universalNecTvCmd(action, 1) ?: return null
                    }
                    else -> 0xF0 to when (action) {
                        "power" -> 0x0B
                        "vol_up" -> 0x0E
                        "vol_down" -> 0x0F
                        "ch_up" -> 0x12
                        "ch_down" -> 0x13
                        "mute" -> 0x0D
                        else -> universalNecTvCmd(action, 1) ?: return null
                    }
                }
                Triple(38000, encodeNec8(addr, cmd), label)
            }

            else -> {
                // Walton / Vision / TCL / Universal TV with 3 standard NEC address variants
                val addr = when (codeSet) {
                    2 -> 0x40
                    3 -> 0x04
                    else -> 0x00
                }
                val cmd = universalNecTvCmd(action, codeSet) ?: return null
                Triple(38000, encodeNec8(addr, cmd), label)
            }
        }
    }

    private fun universalNecTvCmd(action: String, codeSet: Int): Int? {
        if (codeSet == 2) {
            return when (action) {
                "power" -> 0x12
                "mute" -> 0x10
                "vol_up" -> 0x1A
                "vol_down" -> 0x1E
                "ch_up" -> 0x1B
                "ch_down" -> 0x1F
                "source" -> 0x0F
                "menu" -> 0x5B
                "home" -> 0x43
                "up" -> 0x19
                "down" -> 0x1D
                "left" -> 0x42
                "right" -> 0x40
                "ok" -> 0x21
                "back" -> 0x48
                "exit" -> 0x1C
                "info" -> 0x16
                "guide" -> 0x17
                "prev_ch" -> 0x13
                "sleep" -> 0x15
                "aspect" -> 0x18
                "0" -> 0x00
                "1" -> 0x01
                "2" -> 0x02
                "3" -> 0x03
                "4" -> 0x04
                "5" -> 0x05
                "6" -> 0x06
                "7" -> 0x07
                "8" -> 0x08
                "9" -> 0x09
                "play" -> 0x50
                "pause" -> 0x51
                "stop" -> 0x52
                "rewind" -> 0x53
                "fast_forward" -> 0x54
                "red" -> 0x55
                "green" -> 0x56
                "yellow" -> 0x57
                "blue" -> 0x58
                else -> null
            }
        }
        return when (action) {
            "power" -> 0x12
            "mute" -> 0x10
            "vol_up" -> 0x1A
            "vol_down" -> 0x1E
            "ch_up" -> 0x1B
            "ch_down" -> 0x1F
            "source" -> 0x0C
            "menu" -> 0x0D
            "home" -> 0x14
            "up" -> 0x42
            "down" -> 0x43
            "left" -> 0x44
            "right" -> 0x45
            "ok" -> 0x40
            "back" -> 0x41
            "exit" -> 0x1C
            "info" -> 0x0F
            "guide" -> 0x0E
            "prev_ch" -> 0x13
            "sleep" -> 0x15
            "aspect" -> 0x16
            "0" -> 0x00
            "1" -> 0x01
            "2" -> 0x02
            "3" -> 0x03
            "4" -> 0x04
            "5" -> 0x05
            "6" -> 0x06
            "7" -> 0x07
            "8" -> 0x08
            "9" -> 0x09
            "play" -> 0x50
            "pause" -> 0x51
            "stop" -> 0x52
            "rewind" -> 0x53
            "fast_forward" -> 0x54
            "red" -> 0x55
            "green" -> 0x56
            "yellow" -> 0x57
            "blue" -> 0x58
            else -> null
        }
    }

    // --- 2. Fan Signals ---

    private fun buildFanSignal(brandId: String, action: String, codeSet: Int): Triple<Int, IntArray, String>? {
        if (brandId == "minister_superstar_fan") {
            val (addr, cmd) = when (codeSet) {
                2 -> 0x02 to when (action) {
                    "power" -> 0x45
                    "speed_up" -> 0x46
                    "speed_down" -> 0x44
                    "oscillate" -> 0x47
                    "timer" -> 0x43
                    else -> 0x48
                }
                3 -> 0x80 to when (action) {
                    "power" -> 0x12
                    "speed_up" -> 0x1A
                    "speed_down" -> 0x1E
                    "oscillate" -> 0x1B
                    "timer" -> 0x1F
                    else -> 0x10
                }
                else -> 0x00 to when (action) {
                    "power" -> 0x00
                    "speed_up" -> 0x01
                    "speed_down" -> 0x02
                    "oscillate" -> 0x03
                    "timer" -> 0x04
                    else -> 0x05
                }
            }
            return Triple(38000, encodeNec8(addr, cmd), "$brandId Fan ${action.uppercase()}")
        }
        val address = when (brandId) {
            "walton_fan" -> when (codeSet) {
                2 -> 0x40
                3 -> 0x00
                else -> 0x02
            }
            "havells_atomberg" -> when (codeSet) {
                2 -> 0x00
                3 -> 0x20
                else -> 0x80
            }
            else -> when (codeSet) {
                2 -> 0x00
                3 -> 0x80
                else -> 0x01
            }
        }
        val cmd = when (action) {
            "power" -> 0x01
            "speed_up" -> 0x02
            "speed_down" -> 0x03
            "oscillate" -> 0x04
            "timer" -> 0x05
            "mode", "natural" -> 0x06
            "speed_1" -> 0x07
            "speed_2" -> 0x08
            "speed_3" -> 0x09
            "speed_4" -> 0x0A
            "speed_5" -> 0x0B
            "light" -> 0x0C
            "timer_1h" -> 0x0D
            "timer_2h" -> 0x0E
            "timer_4h" -> 0x0F
            "timer_off" -> 0x10
            "reverse" -> 0x11
            else -> return null
        }
        return Triple(38000, encodeNec8(address, cmd), "$brandId Fan ${action.uppercase()}")
    }

    // --- 3. STB / Home Theater / Soundbar Signals ---

    private fun buildStbAudioSignal(brandId: String, action: String, codeSet: Int): Triple<Int, IntArray, String>? {
        val address = when (brandId) {
            "audio_speaker" -> when (codeSet) {
                2 -> 0x00
                3 -> 0x80
                else -> 0x10
            }
            "sony_audio" -> when (codeSet) {
                2 -> 0x10
                3 -> 0x01
                else -> 0x11
            }
            else -> when (codeSet) {
                2 -> 0x00
                3 -> 0x40
                else -> 0x22
            }
        }
        val cmd = when (action) {
            "power" -> 0x01
            "mute" -> 0x02
            "vol_up" -> 0x03
            "vol_down" -> 0x04
            "ch_up" -> 0x05
            "ch_down" -> 0x06
            "play_pause" -> 0x07
            "source" -> 0x08
            "up" -> 0x09
            "down" -> 0x0A
            "left" -> 0x0B
            "right" -> 0x0C
            "ok" -> 0x0D
            "menu" -> 0x0E
            "back" -> 0x0F
            "exit" -> 0x10
            "guide" -> 0x11
            "info" -> 0x12
            "stop" -> 0x13
            "prev_track" -> 0x14
            "next_track" -> 0x15
            "bass_up" -> 0x16
            "bass_down" -> 0x17
            "eq" -> 0x18
            "surround" -> 0x19
            "input_hdmi" -> 0x1A
            "input_bt" -> 0x1B
            "input_aux" -> 0x1C
            "input_usb" -> 0x1D
            "0" -> 0x20
            "1" -> 0x21
            "2" -> 0x22
            "3" -> 0x23
            "4" -> 0x24
            "5" -> 0x25
            "6" -> 0x26
            "7" -> 0x27
            "8" -> 0x28
            "9" -> 0x29
            else -> return null
        }
        return Triple(38000, encodeNec8(address, cmd), "$brandId ${action.uppercase()}")
    }

    // --- 4. RGB LED Light / Bulb / Strip Signals (Standard 24-Key / 44-Key NEC 0x00FF) ---

    private fun buildRgbLightSignal(brandId: String, action: String, codeSet: Int): Triple<Int, IntArray, String>? {
        val address = when (brandId) {
            "rgb_44key" -> if (codeSet == 2) 0xFF else 0x00
            "xiaomi_yeelight" -> if (codeSet == 2) 0x01 else 0x80
            else -> when (codeSet) {
                2 -> 0xEF
                3 -> 0x01
                else -> 0x00
            }
        }
        val cmd = when (action) {
            "bright_up" -> 0x00
            "bright_down" -> 0x01
            "off" -> 0x02
            "on", "power" -> 0x03
            "red" -> 0x04
            "green" -> 0x05
            "blue" -> 0x06
            "white" -> 0x07
            "orange" -> 0x08
            "cyan" -> 0x0A
            "flash" -> 0x0B
            "purple" -> 0x0E
            "strobe" -> 0x0F
            "fade" -> 0x13
            "yellow" -> 0x14
            "pink" -> 0x16
            "smooth" -> 0x17
            "warm" -> 0x19
            else -> return null
        }
        return Triple(38000, encodeNec8(address, cmd), "RGB Light ${action.uppercase()}")
    }

    // --- 5. Projector Signals ---

    private fun buildProjectorSignal(brandId: String, action: String, codeSet: Int): Triple<Int, IntArray, String>? {
        val address16 = when (brandId) {
            "epson_proj" -> when (codeSet) {
                2 -> 0x8355
                3 -> 0x00FF
                else -> 0x5583
            }
            "benq_proj" -> when (codeSet) {
                2 -> 0x0030
                3 -> 0x00FF
                else -> 0x3000
            }
            else -> when (codeSet) {
                2 -> 0xDF20
                3 -> 0x40BF
                else -> 0x00FF
            }
        }
        val cmd8 = when (action) {
            "power" -> if (brandId == "epson_proj") 0x90 else 0x02
            "source" -> if (brandId == "epson_proj") 0x94 else 0x04
            "menu" -> 0x05
            "up" -> 0x06
            "down" -> 0x07
            "left" -> 0x08
            "right" -> 0x09
            "ok" -> 0x0A
            "back" -> 0x0B
            "keystone_up" -> 0x10
            "keystone_down" -> 0x11
            "freeze" -> 0x12
            "blank" -> 0x13
            "zoom_in" -> 0x14
            "zoom_out" -> 0x15
            "vol_up" -> 0x16
            "vol_down" -> 0x17
            "mute" -> 0x18
            else -> return null
        }
        val fullCmd = ((cmd8.inv() and 0xFF) shl 8) or (cmd8 and 0xFF)
        return Triple(38000, encodeNec16(address16, fullCmd), "$brandId Projector ${action.uppercase()}")
    }

    // --- 6. DSLR / Mirrorless Camera Shutter Signals (Real Spec Timings) ---

    private fun buildCameraSignal(brandId: String, action: String, codeSet: Int): Triple<Int, IntArray, String>? {
        return when (brandId) {
            "canon_cam" -> {
                // Canon RC-1 / RC-6 at 32.7 kHz: 500us pulse, 7330us gap (instant) or 5360us gap (2s delay)
                val gap = if (action == "shutter_2s") 5360 else 7330
                Triple(32700, intArrayOf(500, gap, 500), "Canon RC-6 $action")
            }
            "nikon_cam" -> {
                // Nikon ML-L3 at 38 kHz
                val seq = intArrayOf(
                    2000, 27830, 390, 1580, 410, 3580, 400,
                    63200,
                    2000, 27830, 390, 1580, 410, 3580, 400
                )
                Triple(38400, seq, "Nikon ML-L3 $action")
            }
            "sony_cam" -> {
                // Sony RMT-DSLR1 / RMT-DSLR2 (20-bit SIRC at 40 kHz)
                val cmd = when (action) {
                    "shutter_2s" -> 0x37
                    "record" -> 0x48
                    else -> 0x2D // shutter
                }
                val dev = if (codeSet == 2) 0x1E3A else 0x1E3A
                Triple(40000, encodeSony20(device = dev, command = cmd), "Sony Camera $action")
            }
            else -> {
                // Pentax IR shutter at 38 kHz
                val seq = intArrayOf(
                    13000, 3000,
                    1000, 1000, 1000, 1000, 1000, 1000,
                    1000, 1000, 1000, 1000, 1000, 1000, 1000
                )
                Triple(38000, seq, "Pentax Camera $action")
            }
        }
    }

    // --- Real Low-Level Infrared Encoders (microseconds) ---

    // Standard NEC 8-bit address + ~address + 8-bit command + ~command
    private fun encodeNec8(address: Int, command: Int): IntArray {
        val fullAddr = ((address.inv() and 0xFF) shl 8) or (address and 0xFF)
        val fullCmd = ((command.inv() and 0xFF) shl 8) or (command and 0xFF)
        return encodeNecRaw32((fullCmd.toLong() shl 16) or fullAddr.toLong(), leadMark = 9000, leadSpace = 4500)
    }

    private fun encodeNec16(address16: Int, command16: Int): IntArray {
        val data = ((command16.toLong() and 0xFFFFL) shl 16) or (address16.toLong() and 0xFFFFL)
        return encodeNecRaw32(data, leadMark = 9000, leadSpace = 4500)
    }

    // Samsung 32-bit: 16-bit address (0x0707) + 8-bit cmd + ~cmd, 4500us lead mark
    private fun encodeSamsung32(address16: Int, command8: Int): IntArray {
        val fullCmd = ((command8.inv() and 0xFF) shl 8) or (command8 and 0xFF)
        val data = ((fullCmd.toLong() and 0xFFFFL) shl 16) or (address16.toLong() and 0xFFFFL)
        return encodeNecRaw32(data, leadMark = 4500, leadSpace = 4500)
    }

    private fun encodeNecRaw32(lsbFirstBits: Long, leadMark: Int, leadSpace: Int): IntArray {
        val pulses = ArrayList<Int>(68)
        pulses.add(leadMark)
        pulses.add(leadSpace)
        for (i in 0 until 32) {
            val bit = ((lsbFirstBits ushr i) and 1L) == 1L
            pulses.add(560)
            pulses.add(if (bit) 1690 else 560)
        }
        pulses.add(560)
        return pulses.toIntArray()
    }

    // Sony SIRC 12-bit (40 kHz, 3 repeats, ~45ms frame cadence)
    private fun encodeSony12(device: Int, command: Int): IntArray {
        val bits12 = ((device and 0x1F) shl 7) or (command and 0x7F)
        val pulses = ArrayList<Int>(90)
        repeat(3) { rep ->
            pulses.add(2400)
            pulses.add(600)
            for (i in 0 until 12) {
                val bit = ((bits12 ushr i) and 1) == 1
                pulses.add(if (bit) 1200 else 600)
                pulses.add(600)
            }
            if (rep < 2) {
                pulses.add(24000)
            }
        }
        return pulses.toIntArray()
    }

    // Sony SIRC 15-bit (40 kHz)
    private fun encodeSony15(device: Int, command: Int): IntArray {
        val bits15 = ((device and 0xFF) shl 7) or (command and 0x7F)
        val pulses = ArrayList<Int>(105)
        repeat(3) { rep ->
            pulses.add(2400)
            pulses.add(600)
            for (i in 0 until 15) {
                val bit = ((bits15 ushr i) and 1) == 1
                pulses.add(if (bit) 1200 else 600)
                pulses.add(600)
            }
            if (rep < 2) {
                pulses.add(22000)
            }
        }
        return pulses.toIntArray()
    }

    // Sony SIRC 20-bit (for Sony Alpha camera shutter)
    private fun encodeSony20(device: Int, command: Int): IntArray {
        val bits20 = ((device.toLong() and 0x1FFFL) shl 7) or (command.toLong() and 0x7FL)
        val pulses = ArrayList<Int>(135)
        repeat(3) { rep ->
            pulses.add(2400)
            pulses.add(600)
            for (i in 0 until 20) {
                val bit = ((bits20 ushr i) and 1L) == 1L
                pulses.add(if (bit) 1200 else 600)
                pulses.add(600)
            }
            if (rep < 2) {
                pulses.add(20000)
            }
        }
        return pulses.toIntArray()
    }

    // --- Real AC IR Protocol Encoders (38 kHz) ---

    private fun encodeAcFrame(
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
    ): IntArray {
        return when (brandId) {
            "midea" -> when (codeSet) {
                3 -> encodeGree67(powerOn, tempC, mode, fanSpeed, swing, turbo, sleep, eco, lightDisplay, timerHours)
                2 -> encodeMidea48(0xB9, powerOn, tempC, mode, fanSpeed, swing, turbo)
                else -> encodeMidea48(0xB2, powerOn, tempC, mode, fanSpeed, swing, turbo)
            }
            "lg_ac" -> when (codeSet) {
                2 -> encodeLgAc28(powerOn, tempC, mode, fanSpeed, leadMark = 3200, leadSpace = 9800)
                3 -> encodeGree67(powerOn, tempC, mode, fanSpeed, swing, turbo, sleep, eco, lightDisplay, timerHours)
                else -> encodeLgAc28(powerOn, tempC, mode, fanSpeed, leadMark = 8400, leadSpace = 4200)
            }
            "daikin" -> when (codeSet) {
                2 -> encodeDaikin19(powerOn, tempC, mode, fanSpeed, swing, turbo)
                3 -> encodeGree67(powerOn, tempC, mode, fanSpeed, swing, turbo, sleep, eco, lightDisplay, timerHours)
                else -> encodeDaikin8(powerOn, tempC, mode, fanSpeed, swing)
            }
            "samsung_ac" -> when (codeSet) {
                2 -> encodeSamsungAc56(powerOn, tempC, mode, fanSpeed, swing, leadMark = 3100, leadSpace = 8900)
                3 -> encodeGree67(powerOn, tempC, mode, fanSpeed, swing, turbo, sleep, eco, lightDisplay, timerHours)
                else -> encodeSamsungAc56(powerOn, tempC, mode, fanSpeed, swing, leadMark = 3000, leadSpace = 9000)
            }
            "haier_ac" -> when (codeSet) {
                2 -> encodeMidea48(0xB2, powerOn, tempC, mode, fanSpeed, swing, turbo)
                3 -> encodeGree67(powerOn, tempC, mode, fanSpeed, swing, turbo, sleep, eco, lightDisplay, timerHours)
                else -> encodeHaier104(powerOn, tempC, mode, fanSpeed, swing, turbo, sleep)
            }
            "walton_singer_ac" -> when (codeSet) {
                2 -> encodeMidea48(0xB2, powerOn, tempC, mode, fanSpeed, swing, turbo)
                3 -> encodeLgAc28(powerOn, tempC, mode, fanSpeed, leadMark = 8400, leadSpace = 4200)
                else -> encodeGree67(powerOn, tempC, mode, fanSpeed, swing, turbo, sleep, eco, lightDisplay, timerHours)
            }
            else -> {
                // gree_walton (Gree / Walton / Singer / Minister / Universal)
                when (codeSet) {
                    2 -> encodeMidea48(0xB2, powerOn, tempC, mode, fanSpeed, swing, turbo)
                    3 -> encodeHaier104(powerOn, tempC, mode, fanSpeed, swing, turbo, sleep)
                    else -> encodeGree67(powerOn, tempC, mode, fanSpeed, swing, turbo, sleep, eco, lightDisplay, timerHours)
                }
            }
        }
    }

    // Real Gree 67-bit AC Protocol (35 bits + 20ms gap + 32 bits with Gree checksum)
    private fun encodeGree67(
        powerOn: Boolean,
        tempC: Int,
        mode: String,
        fanSpeed: String,
        swing: Boolean,
        turbo: Boolean,
        sleep: Boolean,
        eco: Boolean,
        lightDisplay: Boolean,
        timerHours: Int
    ): IntArray {
        val modeBits = when (mode.lowercase()) {
            "cool" -> 1
            "dry" -> 2
            "fan" -> 3
            "heat" -> 4
            else -> 0 // Auto
        }
        val fanBits = when (fanSpeed.lowercase()) {
            "low" -> 1
            "med" -> 2
            "high" -> 3
            else -> 0 // Auto
        }
        val tempVal = (tempC.coerceIn(16, 30) - 16) and 0x0F
        val timerVal = timerHours.coerceIn(0, 24)

        val b0 = (modeBits and 0x07) or
            (if (powerOn) 0x08 else 0x00) or
            ((fanBits and 0x03) shl 4) or
            (if (swing) 0x40 else 0x00) or
            (if (sleep) 0x80 else 0x00)

        val timerBit = if (timerVal > 0) 0x10 else 0x00
        val b1 = tempVal or timerBit or (((timerVal / 2) and 0x07) shl 5)

        val b2 = (if (turbo) 0x10 else 0x00) or
            (if (lightDisplay) 0x20 else 0x00)

        val b3 = if (eco) 0x20 else 0x50

        val b4 = if (swing) 0x01 else 0x00
        val b5 = 0x20
        val b6 = 0x00
        val checksum = (
            (b0 and 0x0F) + (b1 and 0x0F) + (b2 and 0x0F) + (b3 and 0x0F) +
                ((b4 ushr 4) and 0x0F) + ((b5 ushr 4) and 0x0F) + ((b6 ushr 4) and 0x0F) + 0x0A
            ) and 0x0F
        val b7 = (checksum shl 4) and 0xF0

        val pulses = ArrayList<Int>(150)
        pulses.add(9000)
        pulses.add(4500)

        // Bytes 0..3 (32 bits LSB first)
        for (b in intArrayOf(b0, b1, b2, b3)) {
            for (bitIdx in 0 until 8) {
                val one = ((b ushr bitIdx) and 1) == 1
                pulses.add(620)
                pulses.add(if (one) 1660 else 540)
            }
        }
        // 3 fixed footer bits: 0, 1, 0
        for (bit in intArrayOf(0, 1, 0)) {
            pulses.add(620)
            pulses.add(if (bit == 1) 1660 else 540)
        }
        // 20ms frame separator
        pulses.add(620)
        pulses.add(20000)

        // Bytes 4..7 (32 bits LSB first)
        for (b in intArrayOf(b4, b5, b6, b7)) {
            for (bitIdx in 0 until 8) {
                val one = ((b ushr bitIdx) and 1) == 1
                pulses.add(620)
                pulses.add(if (one) 1660 else 540)
            }
        }
        pulses.add(620)
        return pulses.toIntArray()
    }

    // Real Midea / Carrier / Singer 48-bit AC Protocol ([A, ~A, B, ~B, C, ~C], repeated twice)
    private fun encodeMidea48(
        addrByte: Int,
        powerOn: Boolean,
        tempC: Int,
        mode: String,
        fanSpeed: String,
        swing: Boolean,
        turbo: Boolean
    ): IntArray {
        val bytes = when {
            !powerOn -> intArrayOf(addrByte, addrByte.inv() and 0xFF, 0x7B, 0x84, 0xE0, 0x1F)
            turbo -> intArrayOf(addrByte, addrByte.inv() and 0xFF, 0xF5, 0x0A, 0xA2, 0x5D)
            else -> {
                val b = when (fanSpeed.lowercase()) {
                    "low" -> 0x9F
                    "med" -> 0x5F
                    "high" -> 0x3F
                    else -> 0xBF // Auto
                }
                val tempNibble = when (tempC.coerceIn(17, 30)) {
                    17 -> 0x0
                    18 -> 0x1
                    19 -> 0x3
                    20 -> 0x2
                    21 -> 0x6
                    22 -> 0x7
                    23 -> 0x5
                    24 -> 0x4
                    25 -> 0xC
                    26 -> 0xD
                    27 -> 0x9
                    28 -> 0x8
                    29 -> 0xA
                    else -> 0xB
                }
                val modeBits = when (mode.lowercase()) {
                    "dry" -> 0x04
                    "auto" -> 0x08
                    "heat" -> 0x0C
                    else -> 0x00 // Cool / Fan
                }
                val c = if (mode.equals("Fan", ignoreCase = true)) {
                    0xE4
                } else {
                    ((tempNibble shl 4) and 0xF0) or modeBits
                }
                val swingOrBase = if (swing) {
                    intArrayOf(addrByte, addrByte.inv() and 0xFF, 0x6B, 0x94, 0xE0, 0x1F)
                } else {
                    intArrayOf(addrByte, addrByte.inv() and 0xFF, b, b.inv() and 0xFF, c, c.inv() and 0xFF)
                }
                swingOrBase
            }
        }

        val pulses = ArrayList<Int>(204)
        repeat(2) { rep ->
            pulses.add(4400)
            pulses.add(4400)
            for (byteVal in bytes) {
                // Midea transmits MSB first
                for (bitIdx in 7 downTo 0) {
                    val one = ((byteVal ushr bitIdx) and 1) == 1
                    pulses.add(540)
                    pulses.add(if (one) 1620 else 540)
                }
            }
            pulses.add(540)
            if (rep == 0) pulses.add(5200)
        }
        return pulses.toIntArray()
    }

    // Real LG 28-bit MSB-first AC Protocol
    private fun encodeLgAc28(
        powerOn: Boolean,
        tempC: Int,
        mode: String,
        fanSpeed: String,
        leadMark: Int,
        leadSpace: Int
    ): IntArray {
        val frame28: Int = if (!powerOn) {
            0x88C0051
        } else {
            val modeNibble = when (mode.lowercase()) {
                "dry" -> 1
                "fan" -> 2
                "auto" -> 3
                "heat" -> 4
                else -> 0 // Cool
            }
            val tempNibble = (tempC.coerceIn(18, 30) - 15) and 0x0F
            val fanNibble = when (fanSpeed.lowercase()) {
                "low" -> 0
                "med" -> 2
                "high" -> 4
                else -> 5 // Auto
            }
            val n5 = 0x8
            val n4 = 0x8
            val n3 = 0x0
            val n2 = modeNibble
            val n1 = tempNibble
            val n0 = fanNibble
            val chk = (n5 + n4 + n3 + n2 + n1 + n0) and 0x0F
            (n5 shl 24) or (n4 shl 20) or (n3 shl 16) or (n2 shl 12) or (n1 shl 8) or (n0 shl 4) or chk
        }

        val pulses = ArrayList<Int>(60)
        pulses.add(leadMark)
        pulses.add(leadSpace)
        for (bitIdx in 27 downTo 0) {
            val one = ((frame28 ushr bitIdx) and 1) == 1
            pulses.add(600)
            pulses.add(if (one) 1600 else 550)
        }
        pulses.add(600)
        return pulses.toIntArray()
    }

    // Daikin 8-byte short AC frame
    private fun encodeDaikin8(
        powerOn: Boolean,
        tempC: Int,
        mode: String,
        fanSpeed: String,
        swing: Boolean
    ): IntArray {
        val modeNib = when (mode.lowercase()) {
            "auto" -> 0x00
            "dry" -> 0x02
            "cool" -> 0x03
            "heat" -> 0x04
            "fan" -> 0x06
            else -> 0x03
        }
        val b5 = ((modeNib and 0x07) shl 4) or (if (powerOn) 0x01 else 0x00)
        val b6 = ((tempC.coerceIn(16, 30) * 2) and 0xFF)
        val fanNib = when (fanSpeed.lowercase()) {
            "low" -> 0x30
            "med" -> 0x50
            "high" -> 0x70
            else -> 0xA0
        }
        val b7 = fanNib or (if (swing) 0x0F else 0x00)
        val bytes = intArrayOf(0x11, 0xDA, 0x27, 0x00, 0xC5, b5, b6, 0x00)
        bytes[7] = (bytes.take(7).sum() + b7) and 0xFF
        val full = intArrayOf(0x11, 0xDA, 0x27, 0x00, 0x00, b5, b6, b7, 0x00)
        full[8] = full.take(8).sum() and 0xFF

        val pulses = ArrayList<Int>(160)
        pulses.add(3500)
        pulses.add(1750)
        for (b in full) {
            for (bitIdx in 0 until 8) {
                val one = ((b ushr bitIdx) and 1) == 1
                pulses.add(430)
                pulses.add(if (one) 1300 else 430)
            }
        }
        pulses.add(430)
        return pulses.toIntArray()
    }

    // Daikin 19-byte standard state frame
    private fun encodeDaikin19(
        powerOn: Boolean,
        tempC: Int,
        mode: String,
        fanSpeed: String,
        swing: Boolean,
        turbo: Boolean
    ): IntArray {
        val modeNib = when (mode.lowercase()) {
            "auto" -> 0x00
            "dry" -> 0x02
            "cool" -> 0x03
            "heat" -> 0x04
            "fan" -> 0x06
            else -> 0x03
        }
        val fanNib = when (fanSpeed.lowercase()) {
            "low" -> 0x30
            "med" -> 0x50
            "high" -> 0x70
            else -> 0xA0
        }
        val frame = IntArray(19)
        frame[0] = 0x11
        frame[1] = 0xDA
        frame[2] = 0x27
        frame[3] = 0x00
        frame[4] = 0x00
        frame[5] = ((modeNib and 0x07) shl 4) or (if (powerOn) 0x01 else 0x00)
        frame[6] = ((tempC.coerceIn(16, 30) * 2) and 0xFF)
        frame[8] = fanNib or (if (swing) 0x0F else 0x00)
        frame[13] = if (turbo) 0x01 else 0x00
        frame[16] = 0xC0
        frame[18] = frame.take(18).sum() and 0xFF

        val pulses = ArrayList<Int>(320)
        pulses.add(3500)
        pulses.add(1750)
        for (b in frame) {
            for (bitIdx in 0 until 8) {
                val one = ((b ushr bitIdx) and 1) == 1
                pulses.add(430)
                pulses.add(if (one) 1300 else 430)
            }
        }
        pulses.add(430)
        return pulses.toIntArray()
    }

    // Samsung 56-bit AC frame
    private fun encodeSamsungAc56(
        powerOn: Boolean,
        tempC: Int,
        mode: String,
        fanSpeed: String,
        swing: Boolean,
        leadMark: Int,
        leadSpace: Int
    ): IntArray {
        val tempNib = (tempC.coerceIn(16, 30) - 16) and 0x0F
        val modeBits = when (mode.lowercase()) {
            "cool" -> 1
            "dry" -> 2
            "fan" -> 3
            "heat" -> 4
            else -> 0
        }
        val fanBits = when (fanSpeed.lowercase()) {
            "low" -> 2
            "med" -> 4
            "high" -> 5
            else -> 0
        }
        val bytes = intArrayOf(
            0x02,
            0x92,
            0x0F,
            0x00,
            if (swing) 0x10 else 0x00,
            ((tempNib shl 4) and 0xF0) or (fanBits and 0x07),
            (if (powerOn) 0xF0 else 0xC0) or (modeBits and 0x07)
        )
        val pulses = ArrayList<Int>(120)
        pulses.add(leadMark)
        pulses.add(leadSpace)
        for (b in bytes) {
            for (bitIdx in 0 until 8) {
                val one = ((b ushr bitIdx) and 1) == 1
                pulses.add(500)
                pulses.add(if (one) 1500 else 500)
            }
        }
        pulses.add(500)
        return pulses.toIntArray()
    }

    // Haier 104-bit (13-byte) AC frame
    private fun encodeHaier104(
        powerOn: Boolean,
        tempC: Int,
        mode: String,
        fanSpeed: String,
        swing: Boolean,
        turbo: Boolean,
        sleep: Boolean
    ): IntArray {
        val tempVal = (tempC.coerceIn(16, 30) - 16) and 0x0F
        val modeBits = when (mode.lowercase()) {
            "cool" -> 1
            "dry" -> 2
            "heat" -> 4
            "fan" -> 6
            else -> 0
        }
        val fanBits = when (fanSpeed.lowercase()) {
            "high" -> 1
            "med" -> 2
            "low" -> 3
            else -> 5
        }
        val bytes = IntArray(13)
        bytes[0] = 0xA6
        bytes[1] = ((tempVal shl 4) and 0xF0) or (if (swing) 0x0C else 0x00)
        bytes[4] = if (powerOn) 0x40 else 0x00
        bytes[5] = ((fanBits and 0x07) shl 5)
        bytes[6] = if (turbo) 0x02 else 0x00
        bytes[7] = ((modeBits and 0x07) shl 5) or (if (sleep) 0x40 else 0x00)
        bytes[12] = bytes.take(12).sum() and 0xFF

        val pulses = ArrayList<Int>(220)
        pulses.add(3000)
        pulses.add(3000)
        pulses.add(3000)
        pulses.add(4500)
        for (b in bytes) {
            for (bitIdx in 7 downTo 0) {
                val one = ((b ushr bitIdx) and 1) == 1
                pulses.add(520)
                pulses.add(if (one) 1650 else 550)
            }
        }
        pulses.add(520)
        return pulses.toIntArray()
    }

    companion object {
        private const val PREFS_NAME = "myra_ir_remote_prefs"
        private const val KEY_CUSTOM_BUTTONS = "custom_ir_buttons_json"
        private const val KEY_PREFERRED_BRAND_PREFIX = "preferred_brand_"
        private const val KEY_PREFERRED_CODESET_PREFIX = "preferred_codeset_"

        val BRAND_PROFILES = listOf(
            // TV
            IrBrandProfile("universal_tv", "Walton / Vision / TCL", IrApplianceCategory.TV),
            IrBrandProfile("walton_vision_alt", "Walton / Minister / Vision #2", IrApplianceCategory.TV),
            IrBrandProfile("tcl_haier", "TCL / Haier / Konka TV", IrApplianceCategory.TV),
            IrBrandProfile("samsung", "Samsung TV", IrApplianceCategory.TV),
            IrBrandProfile("lg", "LG TV", IrApplianceCategory.TV),
            IrBrandProfile("sony", "Sony Bravia", IrApplianceCategory.TV),
            IrBrandProfile("mi_xiaomi", "Xiaomi / Mi TV", IrApplianceCategory.TV),
            IrBrandProfile("hisense_philips", "Hisense / Singer / Philips", IrApplianceCategory.TV),
            IrBrandProfile("panasonic_toshiba", "Panasonic / Toshiba", IrApplianceCategory.TV),

            // AC
            IrBrandProfile("gree_walton", "Gree / Walton / Singer", IrApplianceCategory.AC),
            IrBrandProfile("walton_singer_ac", "Walton / Singer / Minister AC", IrApplianceCategory.AC),
            IrBrandProfile("midea", "Midea / Carrier / General", IrApplianceCategory.AC),
            IrBrandProfile("daikin", "Daikin AC", IrApplianceCategory.AC),
            IrBrandProfile("lg_ac", "LG Dual Inverter", IrApplianceCategory.AC),
            IrBrandProfile("samsung_ac", "Samsung AC", IrApplianceCategory.AC),
            IrBrandProfile("haier_ac", "Haier / Hisense AC", IrApplianceCategory.AC),

            // Fan
            IrBrandProfile("universal_fan", "Universal IR Fan", IrApplianceCategory.FAN),
            IrBrandProfile("walton_fan", "Walton / Vision Fan", IrApplianceCategory.FAN),
            IrBrandProfile("minister_superstar_fan", "Minister / SuperStar / Click", IrApplianceCategory.FAN),
            IrBrandProfile("havells_atomberg", "Atomberg / Havells", IrApplianceCategory.FAN),

            // STB & Audio
            IrBrandProfile("universal_stb", "DTH / Akash / Set-Top Box", IrApplianceCategory.STB_AUDIO),
            IrBrandProfile("audio_speaker", "Home Theater / Soundbar", IrApplianceCategory.STB_AUDIO),
            IrBrandProfile("sony_audio", "Sony / JBL / Microlab", IrApplianceCategory.STB_AUDIO),

            // RGB Light
            IrBrandProfile("rgb_24key", "24-Key LED Bulb / Strip", IrApplianceCategory.RGB_LIGHT),
            IrBrandProfile("rgb_44key", "44-Key RGB Controller", IrApplianceCategory.RGB_LIGHT),
            IrBrandProfile("xiaomi_yeelight", "Smart Lamp / Ceiling LED", IrApplianceCategory.RGB_LIGHT),

            // Projector
            IrBrandProfile("epson_proj", "Epson Projector", IrApplianceCategory.PROJECTOR),
            IrBrandProfile("benq_proj", "BenQ / Optoma", IrApplianceCategory.PROJECTOR),
            IrBrandProfile("universal_proj", "Wanbo / Mini LED", IrApplianceCategory.PROJECTOR),

            // Camera
            IrBrandProfile("canon_cam", "Canon EOS (RC-6)", IrApplianceCategory.CAMERA),
            IrBrandProfile("nikon_cam", "Nikon (ML-L3)", IrApplianceCategory.CAMERA),
            IrBrandProfile("sony_cam", "Sony Alpha (RMT)", IrApplianceCategory.CAMERA),
            IrBrandProfile("pentax_cam", "Pentax / IR Trigger", IrApplianceCategory.CAMERA)
        )

        @Volatile
        private var INSTANCE: IrRemoteEngine? = null

        fun getInstance(context: Context): IrRemoteEngine {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: IrRemoteEngine(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
