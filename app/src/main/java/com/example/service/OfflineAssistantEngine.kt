package com.example.service

import android.content.Context
import com.example.core.PersonalProfileJson
import com.example.data.model.AiMemory
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class OfflineReplyResult(
    val replyText: String,
    val executedActionNote: String? = null,
    val memoryToSave: Pair<String, String>? = null,
    val profileFieldUpdate: Pair<String, String>? = null
)

class OfflineAssistantEngine(
    private val systemControl: SystemControlEngine,
    private val pcHidController: PcHidController? = null,
    private val bluetoothPeer: BluetoothPeerController? = null,
    private val irEngine: IrRemoteEngine? = null,
    private val appContext: Context? = null
) {

    suspend fun generateOfflineResponse(
        prompt: String,
        assistantName: String,
        profile: PersonalProfileJson,
        memories: List<AiMemory>,
        languageTag: String
    ): OfflineReplyResult {
        val lower = prompt.lowercase(Locale.ROOT).trim()
        val isBengali = languageTag.startsWith("bn") || prompt.any { it in '\u0980'..'\u09FF' }
        val userName = profile.nickname.ifBlank { profile.fullName }.ifBlank { if (isBengali) "বস" else "there" }

        // 0. Offline PC Bluetooth HID Control (works offline without internet!)
        if (pcHidController != null && containsAny(lower, "pc ", "পিসি", "কম্পিউটার", "computer ", "laptop ")) {
            val resMsg: String? = when {
                containsAny(lower, "copy", "কপি") -> pcHidController.sendShortcut("copy")
                containsAny(lower, "paste", "পেস্ট", "pest") -> pcHidController.sendShortcut("paste")
                containsAny(lower, "cut", "কাট") -> pcHidController.sendShortcut("cut")
                containsAny(lower, "undo", "আনডু") -> pcHidController.sendShortcut("undo")
                containsAny(lower, "enter", "এন্টার") -> pcHidController.sendSpecialKey("ENTER")
                containsAny(lower, "right click", "ডান ক্লিক") -> {
                    if (pcHidController.clickMouse(PcHidController.MOUSE_RIGHT)) "Sent Right Click to PC" else "Connect your PC via Bluetooth HID first."
                }
                containsAny(lower, "click", "ক্লিক") -> {
                    if (pcHidController.clickMouse(PcHidController.MOUSE_LEFT)) "Sent Left Click to PC" else "Connect your PC via Bluetooth HID first."
                }
                containsAny(lower, "type ", "লিখো ") -> {
                    val toType = prompt.replace(Regex("(?i).*?(type|লিখো)\\s+"), "").trim()
                    if (toType.isNotBlank()) pcHidController.typeText(toType, pressEnterAfter = false) else null
                }
                containsAny(lower, "open ", "খোলো") -> {
                    val target = prompt.replace(Regex("(?i).*?(open|খোলো)\\s+"), "").trim()
                    if (target.isNotBlank()) pcHidController.runPcLaunchWorkflow(target) else null
                }
                else -> null
            }
            if (resMsg != null) {
                val reply = if (isBengali) "PC কমান্ড: $resMsg" else resMsg
                return OfflineReplyResult(replyText = reply, executedActionNote = resMsg)
            }
        }

        // 0a. Offline Live Screen Analysis from Accessibility tree
        if (isScreenAnalysisRequest(prompt)) {
            return buildOfflineScreenAnalysisReply(isBengali, userName)
        }

        // 1. Offline Device Action Execution
        // Volume command
        if (containsAny(lower, "volume", "ভলিউম", "সাউন্ড")) {
            val pct = normalizeBengaliDigits(lower).filter { it.isDigit() }.toIntOrNull()
            if (pct != null) {
                systemControl.setMediaVolumePercent(pct)
                val clamped = pct.coerceIn(0, 100)
                val msg = if (isBengali) {
                    "অফলাইন মোডে মিডিয়া ভলিউম $clamped% করা হয়েছে, $userName।"
                } else {
                    "Media volume set to $clamped% in offline mode."
                }
                return OfflineReplyResult(msg, executedActionNote = "Volume set to $clamped%")
            }
        }

        // 0b. Instant App Navigation, Scrolling, Clicking, Flashlight, IR & Remote Phone Commands
        tryQuickDeviceCommand(prompt, assistantName, isBengali, profile)?.let { return it }

        // Open app command
        if (lower.startsWith("open ") || containsAny(lower, "খোলো", "ওপেন করো", "ওপেন কর", "চালু করো", "যাও")) {
            val appQuery = prompt
                .replace(Regex("(?i)^open\\s+"), "")
                .replace("ওপেন করো", "")
                .replace("ওপেন কর", "")
                .replace("খোলো", "")
                .replace("চালু করো", "")
                .replace("তে যাও", "")
                .replace("এ যাও", "")
                .replace("যাও তো", "")
                .replace("যাও", "")
                .replace("আবার", "")
                .replace("এবার", "")
                .replace("অ্যাপটি", "")
                .replace("অ্যাপটা", "")
                .replace("অ্যাপ", "")
                .trim()
            if (appQuery.isNotBlank()) {
                val opened = systemControl.launchAppByNameOrPackage(appQuery)
                val msg = if (opened) {
                    if (isBengali) "$appQuery খুলছি $userName। $appQuery আপনার জন্য তৈরি!" else "Opening $appQuery for you."
                } else {
                    if (isBengali) "'$appQuery' নামের অ্যাপটি ডিভাইসে খুঁজে পাওয়া যায়নি $userName।" else "Could not find an installed app matching '$appQuery'."
                }
                return OfflineReplyResult(
                    replyText = msg,
                    executedActionNote = if (opened) "Launched $appQuery" else null
                )
            }
        }

        // Phone call command
        if (lower.startsWith("call ") || containsAny(lower, "কল করো", "ফোন দাও")) {
            val target = prompt
                .replace(Regex("(?i)^call\\s+"), "")
                .replace("কল করো", "")
                .replace("ফোন দাও", "")
                .trim()
            if (target.isNotBlank()) {
                val callNote = systemControl.placePhoneCall(target)
                return OfflineReplyResult(callNote, executedActionNote = callNote)
            }
        }

        // Remember / Save fact or personal profile routine offline to JSON
        if (lower.startsWith("remember ") || lower.startsWith("note ") ||
            lower.startsWith("মনে রাখ") || lower.startsWith("মনে রেখ") ||
            lower.startsWith("সেভ কর") || lower.startsWith("সেভ রাখ") ||
            lower.contains("ভুলে যেও না")
        ) {
            val content = prompt
                .replace(Regex("(?i)^(remember|note)\\s+(that\\s+)?"), "")
                .replace(Regex("(মনে রাখবে|মনে রাখো|মনে রাখ|মনে রেখো|সেভ করো|সেভ রাখো|ভুলে যেও না)\\s*(যে\\s*)?"), "")
                .trim()
            if (content.isNotBlank()) {
                val detectedField = when {
                    containsAny(lower, "birth", "dob", "জন্ম") -> "dateOfBirth"
                    containsAny(lower, "morning", "সকাল") -> "morningRoutine"
                    containsAny(lower, "afternoon", "noon", "দুপুর") -> "afternoonRoutine"
                    containsAny(lower, "night", "রাত", "ঘুম") -> "nightRoutine"
                    containsAny(lower, "food", "meal", "খাবার") -> "foodRoutine"
                    containsAny(lower, "medicine", "med", "ওষুধ", "ঔষধ") -> "medicineRoutine"
                    containsAny(lower, "dislike", "অপছন্দ") -> "dislikes"
                    containsAny(lower, "like", "পছন্দ") -> "likes"
                    else -> null
                }
                val msg = if (isBengali) {
                    "ঠিক আছে $userName, আমি এটি মেমোরিতে সেভ করে রেখেছি: \"$content\""
                } else {
                    "Got it $userName — saved to your local memory: \"$content\""
                }
                return OfflineReplyResult(
                    replyText = msg,
                    executedActionNote = "Saved to Memory Vault",
                    memoryToSave = ("কথোপকথন মেমোরি" to content),
                    profileFieldUpdate = detectedField?.let { it to content }
                )
            }
        }

        // Battery / System Telemetry
        if (containsAny(lower, "battery", "ব্যাটারি", "চার্জ", "storage", "স্টোরেজ", "ram", "র‍্যাম")) {
            val t = systemControl.readTelemetry(0.75f)
            val volPct = if (t.mediaMaxVolume > 0) (t.mediaVolume * 100) / t.mediaMaxVolume else 0
            val ramFreeMb = (t.ramTotalMb - t.ramUsedMb).coerceAtLeast(0L)
            val msg = if (isBengali) {
                "ডিভাইস স্ট্যাটাস (অফলাইন):\n• ব্যাটারি: ${t.batteryPercent}% (${if (t.isCharging) "চার্জ হচ্ছে" else "ব্যাটারিতে চলছে"})\n• মিডিয়া ভলিউম: $volPct%\n• ফ্রি স্টোরেজ: ${t.storageFreeGb} GB\n• ফ্রি RAM: $ramFreeMb MB"
            } else {
                "Device Telemetry (Offline):\n• Battery: ${t.batteryPercent}% (${if (t.isCharging) "Charging" else "On battery"})\n• Media Volume: $volPct%\n• Free Storage: ${t.storageFreeGb} GB\n• Available RAM: $ramFreeMb MB"
            }
            return OfflineReplyResult(msg)
        }

        // Time / Date
        if (containsAny(lower, "time", "সময়", "কয়টা বাজে", "date", "তারিখ", "আজ কি বার")) {
            val now = Date()
            val timeStr = SimpleDateFormat("hh:mm a, EEEE, dd MMM yyyy", Locale.getDefault()).format(now)
            val msg = if (isBengali) "এখন সময় ও তারিখ: $timeStr" else "Current date and time: $timeStr"
            return OfflineReplyResult(msg)
        }

        // 2. Personal JSON Profile & Routine Queries
        if (containsAny(lower, "birth", "dob", "জন্ম", "বয়স", "age")) {
            val dob = profile.dateOfBirth
            val msg = if (dob.isNotBlank()) {
                if (isBengali) "$userName, আপনার সংরক্ষিত জন্ম তারিখ হলো: $dob।" else "$userName, your saved date of birth is $dob."
            } else {
                if (isBengali) "আপনার জন্ম তারিখ এখনো JSON প্রোফাইলে যোগ করা হয়নি। Settings -> Personal Data (JSON) থেকে যোগ করতে পারেন।" else "Your date of birth isn't saved in your JSON profile yet. Add it in Settings -> Personal Data (JSON)."
            }
            return OfflineReplyResult(msg)
        }

        if (containsAny(lower, "medicine", "med", "pill", "tablet", "ওষুধ", "মেডিসিন", "ট্যাবলেট")) {
            val med = profile.medicineRoutine
            val msg = if (med.isNotBlank()) {
                if (isBengali) "আপনার সেভ করা ওষুধের রুটিন:\n$med" else "Your saved medicine routine:\n$med"
            } else {
                if (isBengali) "ওষুধের কোনো রুটিন এখনো JSON ফাইলে সেভ করা নেই।" else "No medicine routine is saved in your JSON file yet."
            }
            return OfflineReplyResult(msg)
        }

        if (containsAny(lower, "food", "meal", "eat", "diet", "lunch", "breakfast", "dinner", "খাবার", "খাওয়া", "নাস্তা")) {
            val food = profile.foodRoutine
            val msg = if (food.isNotBlank() || profile.likes.isNotBlank() || profile.dislikes.isNotBlank()) {
                buildString {
                    if (food.isNotBlank()) {
                        appendLine(if (isBengali) "খাবারের রুটিন: $food" else "Food Routine: $food")
                    }
                    if (profile.likes.isNotBlank()) {
                        appendLine(if (isBengali) "পছন্দ: ${profile.likes}" else "Likes: ${profile.likes}")
                    }
                    if (profile.dislikes.isNotBlank()) {
                        appendLine(if (isBengali) "অপছন্দ: ${profile.dislikes}" else "Dislikes: ${profile.dislikes}")
                    }
                }.trim()
            } else {
                if (isBengali) "আপনার খাবারের রুটিন এখনো JSON ফাইলে সেভ করা নেই।" else "No food routine is saved in your JSON file yet."
            }
            return OfflineReplyResult(msg)
        }

        if (containsAny(lower, "morning", "সকাল")) {
            val m = profile.morningRoutine
            val msg = if (m.isNotBlank()) {
                if (isBengali) "আপনার সকালের রুটিন:\n$m" else "Your morning routine:\n$m"
            } else {
                if (isBengali) "সকালের রুটিন এখনো সেভ করা নেই।" else "No morning routine saved in JSON yet."
            }
            return OfflineReplyResult(msg)
        }

        if (containsAny(lower, "afternoon", "noon", "দুপুর")) {
            val a = profile.afternoonRoutine
            val msg = if (a.isNotBlank()) {
                if (isBengali) "আপনার দুপুরের রুটিন:\n$a" else "Your afternoon routine:\n$a"
            } else {
                if (isBengali) "দুপুরের রুটিন এখনো সেভ করা নেই।" else "No afternoon routine saved in JSON yet."
            }
            return OfflineReplyResult(msg)
        }

        if (containsAny(lower, "night", "sleep", "bed", "রাত", "ঘুম")) {
            val n = profile.nightRoutine
            val msg = if (n.isNotBlank()) {
                if (isBengali) "আপনার রাতের রুটিন:\n$n" else "Your night routine:\n$n"
            } else {
                if (isBengali) "রাতের রুটিন এখনো সেভ করা নেই।" else "No night routine saved in JSON yet."
            }
            return OfflineReplyResult(msg)
        }

        if (containsAny(lower, "like", "dislike", "favorite", "prefer", "পছন্দ", "অপছন্দ", "ভালোবাসি")) {
            val msg = if (profile.likes.isNotBlank() || profile.dislikes.isNotBlank()) {
                buildString {
                    if (profile.likes.isNotBlank()) {
                        appendLine(if (isBengali) "পছন্দ: ${profile.likes}" else "Likes: ${profile.likes}")
                    }
                    if (profile.dislikes.isNotBlank()) {
                        appendLine(if (isBengali) "অপছন্দ: ${profile.dislikes}" else "Dislikes: ${profile.dislikes}")
                    }
                }.trim()
            } else {
                if (isBengali) "আপনার পছন্দ ও অপছন্দ এখনো JSON ফাইলে যোগ করা হয়নি।" else "No likes/dislikes saved in your JSON profile yet."
            }
            return OfflineReplyResult(msg)
        }

        if (containsAny(lower, "routine", "profile", "my data", "about me", "রুটিন", "আমার তথ্য", "আমার সম্পর্কে", "json")) {
            val summary = profile.toPromptContext()
            val msg = if (isBengali) {
                "ডিভাইসের JSON ফাইল থেকে আপনার তথ্য:\n$summary"
            } else {
                "Here is your saved local JSON profile:\n$summary"
            }
            return OfflineReplyResult(msg)
        }

        if (containsAny(lower, "hi", "hello", "hey", "assalam", "হ্যালো", "হাই", "কেমন আছ", "সালাম")) {
            val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            val routineHint = when {
                hour < 12 && profile.morningRoutine.isNotBlank() ->
                    if (isBengali) " সকালের রুটিন মনে আছে: ${profile.morningRoutine}" else " Morning routine: ${profile.morningRoutine}"
                hour in 12..17 && profile.afternoonRoutine.isNotBlank() ->
                    if (isBengali) " দুপুরের রুটিন মনে আছে: ${profile.afternoonRoutine}" else " Afternoon routine: ${profile.afternoonRoutine}"
                hour >= 18 && profile.nightRoutine.isNotBlank() ->
                    if (isBengali) " রাতের রুটিন মনে আছে: ${profile.nightRoutine}" else " Night routine: ${profile.nightRoutine}"
                else -> ""
            }
            val msg = if (isBengali) {
                "আমি তো দারুণ ভালো আছি $userName! আপনি কেমন আছেন?$routineHint"
            } else {
                "I'm doing great $userName! Always happy talking with you. How are you doing today?$routineHint"
            }
            return OfflineReplyResult(msg)
        }

        // 3. Explicit summary of stored memories or keyword search in cached AiMemory entries
        if (containsAny(
                lower,
                "আমার মেমোরি", "কী মনে আছে", "কি মনে আছে", "আগের কথা", "আমার সাথে বলা",
                "তুমি কি জানো", "তুমি কী জানো", "what do you remember", "my memories", "recall"
            )
        ) {
            val memList = memories.take(6)
            val msg = if (memList.isNotEmpty() || profile.hasAnyData()) {
                buildString {
                    if (isBengali) appendLine("$userName, আপনার মেমোরিতে যা সংরক্ষিত আছে:")
                    else appendLine("$userName, here is what I remember about you:")
                    if (profile.hasAnyData()) {
                        appendLine(profile.toPromptContext())
                    }
                    memList.forEach { m -> appendLine("• ${m.title}: ${m.content}") }
                }.trim()
            } else {
                if (isBengali) "এখনও কোনো মেমোরি সেভ করা নেই $userName।" else "No memories saved yet."
            }
            return OfflineReplyResult(msg)
        }

        val stopWords = setOf("আমি", "আমার", "তুমি", "তোমার", "কি", "কী", "এই", "সেই", "এবং", "আর", "করে", "হয়", "হয়", "the", "and", "for", "you", "my", "is", "are", "what")
        val tokens = lower.split(Regex("\\s+")).filter { it.length >= 2 && it !in stopWords }
        val matchingMemories = memories.filter { mem ->
            tokens.any { tok ->
                mem.title.lowercase(Locale.ROOT).contains(tok) ||
                    mem.content.lowercase(Locale.ROOT).contains(tok)
            }
        }.take(6)

        if (matchingMemories.isNotEmpty()) {
            val formatted = matchingMemories.joinToString("\n") { "• ${it.title}: ${it.content}" }
            val msg = if (isBengali) {
                "আপনার সেভ করা মেমোরি থেকে পাওয়া তথ্য:\n$formatted"
            } else {
                "Found in your saved memory:\n$formatted"
            }
            return OfflineReplyResult(msg)
        }

        // 4. General Offline Fallback with Personalized Context
        val fallback = if (isBengali) {
            buildString {
                appendLine("$userName, ইন্টারনেট সংযোগ না থাকায় আমি এখন অফলাইন JSON মোডে কাজ করছি।")
                if (profile.hasAnyData()) {
                    appendLine("আপনার জন্ম তারিখ, সকাল-দুপুর-রাতের রুটিন, খাবার ও ওষুধের তালিকা আমার কাছে সেভ আছে — এগুলো সম্পর্কে জিজ্ঞাসা করতে পারেন।")
                } else {
                    appendLine("Settings -> Personal Data (JSON) থেকে আপনার জন্ম তারিখ ও রুটিন সেভ করলে আমি অফলাইনেও সব মনে রাখবো।")
                }
                append("এছাড়া অফলাইনে ভলিউম কমানো/বাড়ানো, স্ক্রিন এনালাইসিস, স্ক্রল, অ্যাপ খোলা বা কল করা যাবে।")
            }
        } else {
            buildString {
                appendLine("$userName, you're currently offline, so I'm running from your local JSON vault.")
                if (profile.hasAnyData()) {
                    appendLine("I still remember your saved DOB, morning/afternoon/night routines, food & medicine schedule, and likes/dislikes — ask about any of them anytime.")
                } else {
                    appendLine("Add your profile & routines under Settings -> Personal Data (JSON) so I remember everything offline too.")
                }
                append("You can also run offline device commands like 'volume 60', 'analyze screen', 'scroll down', 'open WhatsApp', or 'call Mom'.")
            }
        }
        return OfflineReplyResult(fallback)
    }

    fun buildOfflineScreenAnalysisReply(
        isBengali: Boolean,
        userName: String = if (isBengali) "বস" else "there"
    ): OfflineReplyResult {
        MyraAccessibilityService.refreshSnapshot()
        val snap = MyraAccessibilityService.latestSnapshot.value
        val connected = MyraAccessibilityService.isConnected.value
        if (!connected && snap == null) {
            val msg = if (isBengali) {
                "স্ক্রিন এনালাইসিস করার জন্য Settings -> Permissions থেকে MYRA Screen Reader চালু করে দিন $userName।"
            } else {
                "Enable MYRA Screen Reader in Settings -> Permissions so I can read and analyze your active screen."
            }
            return OfflineReplyResult(msg)
        }
        if (snap == null || (snap.extractedText.isBlank() && snap.clickableElements.isEmpty())) {
            val msg = if (isBengali) {
                "এই মুহূর্তে স্ক্রিনে কোনো পাঠযোগ্য লেখা বা বাটন পাওয়া যাচ্ছে না $userName।"
            } else {
                "I couldn't read any visible text or buttons on this screen right now."
            }
            return OfflineReplyResult(msg)
        }
        val topItems = snap.clickableElements.take(5).joinToString(", ")
        val topLines = snap.extractedText.lines().map { it.trim() }.filter { it.isNotBlank() }.take(5).joinToString(" | ")
        val msg = if (isBengali) {
            buildString {
                append("এখন আপনার স্ক্রিনে '${snap.appLabel}' অ্যাপ খোলা আছে। ")
                if (topItems.isNotBlank()) {
                    append("মূল আইটেম বা বাটনগুলো হলো: $topItems। ")
                } else if (topLines.isNotBlank()) {
                    append("স্ক্রিনে লেখা দেখা যাচ্ছে: $topLines। ")
                }
                append("চাইলে কোনো নাম বা নম্বর বললে আমি সেটিতে ক্লিক বা স্ক্রল করে দেব।")
            }
        } else {
            buildString {
                append("You currently have '${snap.appLabel}' open. ")
                if (topItems.isNotBlank()) {
                    append("Visible items include: $topItems. ")
                } else if (topLines.isNotBlank()) {
                    append("Visible text: $topLines. ")
                }
                append("Tell me which item to tap or ask me to scroll anytime.")
            }
        }
        return OfflineReplyResult(msg, executedActionNote = "Screen Analyzed: ${snap.appLabel}")
    }

    suspend fun tryQuickDeviceCommand(
        prompt: String,
        assistantName: String = "MYRA",
        isBengali: Boolean = prompt.any { it in '\u0980'..'\u09FF' },
        profile: PersonalProfileJson? = null
    ): OfflineReplyResult? {
        val lower = prompt.lowercase(Locale.ROOT).trim()
        val normalizedDigits = normalizeBengaliDigits(lower)

        // 0. Smart Voice Bluetooth Connect, Scan, Disconnect & Auto-Connect Paired Devices
        val hasBtContext = containsAny(
            lower,
            "bluetooth", "ব্লুটুথ", "পেয়ার", "পেয়ার", "pair", "wireless", "হাইড", "hid"
        )
        val hasDeviceTargetNoun = containsAny(
            lower,
            "speaker", "headphone", "headset", "earbud", "neckband", "airpod", "audio",
            "tv", "smart tv", "laptop", "pc", "computer", "desktop", "tablet", "device", "remote",
            "স্পিকার", "হেডফোন", "ইয়ারবাড", "ইয়ারবাড", "টিভি", "ল্যাপটপ", "পিসি", "কম্পিউটার", "ট্যাবলেট", "ডিভাইস", "রিমোট"
        )
        if (bluetoothPeer != null) {
            if (containsAny(lower, "disconnect", "unlink", "ডিসকানেক্ট", "বিচ্ছিন্ন") &&
                (hasBtContext || hasDeviceTargetNoun || containsAny(lower, "ফোন", "phone"))
            ) {
                val res = bluetoothPeer.disconnectAllBluetoothByVoice(pcHidController, isBengali)
                return OfflineReplyResult(res.replyText, executedActionNote = res.actionNote)
            }
            if (hasBtContext && containsAny(lower, "scan", "search", "find", "discover", "স্ক্যান", "খোঁজো", "খুঁজে", "দেখো", "লিস্ট")) {
                val res = bluetoothPeer.scanBluetoothByVoice(isBengali)
                return OfflineReplyResult(res.replyText, executedActionNote = res.actionNote)
            }
            val wantsBtConnect = (hasBtContext && containsAny(lower, "connect", "pair", "link", "auto", "on", "enable", "কানেক্ট", "সংযুক্ত", "লিংক", "পেয়ার", "পেয়ার", "জুড়ে", "জুড়ে", "লাগাও", "চালু", "করো", "কর", "দাও")) ||
                (containsAny(lower, "connect", "pair", "কানেক্ট", "সংযুক্ত", "লিংক", "জুড়ে", "জুড়ে", "পেয়ার", "পেয়ার") &&
                    (hasDeviceTargetNoun || containsAny(lower, "অন্য ফোন", "সেকেন্ড ফোন", "আরেক ফোন", "second phone", "other phone")))
            if (wantsBtConnect) {
                val preferPeer = containsAny(
                    lower,
                    "অন্য ফোন", "সেকেন্ড ফোন", "আরেক ফোন", "দ্বিতীয় ফোন", "দ্বিতীয় ফোন",
                    "other phone", "second phone", "remote phone", "peer phone", "phone link"
                )
                val res = bluetoothPeer.connectBluetoothByVoice(
                    rawQuery = prompt,
                    pcHid = pcHidController,
                    preferPeerLink = preferPeer,
                    isBengali = isBengali
                )
                return OfflineReplyResult(res.replyText, executedActionNote = res.actionNote)
            }
        }

        // Voice controls for active Bluetooth HID Remote (Media, Volume, D-Pad, Camera Shutter)
        if (pcHidController != null && pcHidController.state.value.isReadyToSend) {
            val btRemoteAction: Pair<String, Boolean>? = when {
                containsAny(lower, "camera shutter", "take photo", "ক্যামেরা শাটার", "ছবি তোলো রিমোট") -> "camera_shutter" to true
                hasBtContext || containsAny(lower, "remote", "রিমোট") -> when {
                    containsAny(lower, "play", "pause", "প্লে", "পজ", "থামাও") -> "play_pause" to true
                    containsAny(lower, "next", "পরের", "নেক্সট") -> "next" to true
                    containsAny(lower, "prev", "previous", "আগের") -> "prev" to true
                    containsAny(lower, "mute", "মিউট") -> "mute" to true
                    containsAny(lower, "vol up", "volume up", "ভলিউম বাড়া", "সাউন্ড বাড়া") -> "vol_up" to true
                    containsAny(lower, "vol down", "volume down", "ভলিউম কমা", "সাউন্ড কমা") -> "vol_down" to true
                    containsAny(lower, "home", "হোম") -> "home" to true
                    containsAny(lower, "back", "ব্যাক") -> "back" to true
                    containsAny(lower, "menu", "মেনু") -> "menu" to true
                    containsAny(lower, "ok", "enter", "ওকে", "এন্টার") -> "ok" to false
                    else -> null
                }
                else -> null
            }
            if (btRemoteAction != null) {
                val (act, isConsumer) = btRemoteAction
                val note = if (isConsumer) pcHidController.sendConsumerCommand(act) else pcHidController.sendRemoteDpad(act)
                val reply = if (isBengali) "ব্লুটুথ রিমোট: $note" else note
                return OfflineReplyResult(reply, executedActionNote = note)
            }
        }

        // Remote Android Phone via Bluetooth Peer Link
        val targetsRemotePhone = containsAny(
            lower,
            "অন্য ফোন", "সেকেন্ড ফোন", "আরেক ফোন", "দ্বিতীয় ফোন", "দ্বিতীয় ফোন",
            "other phone", "second phone", "remote phone", "peer phone"
        )
        if (targetsRemotePhone) {
            val peer = bluetoothPeer
            val isLinked = peer?.linkState?.value == PeerLinkState.CONNECTED_CONTROLLER ||
                peer?.linkState?.value == PeerLinkState.CONNECTED_RECEIVER
            if (peer == null || !isLinked) {
                val msg = if (isBengali) {
                    "আগে Settings বা Control -> Phone Link থেকে ব্লুটুথ দিয়ে দ্বিতীয় অ্যান্ড্রয়েড ফোনটি কানেক্ট করুন।"
                } else {
                    "Please connect your second Android phone first in Control -> Phone Link."
                }
                return OfflineReplyResult(msg)
            }
            when {
                containsAny(lower, "flashlight", "torch", "flash", "ফ্লাশ", "ফ্ল্যাশ", "টর্চ", "লাইট") -> {
                    val turnOff = containsAny(lower, "off", "বন্ধ", "অফ", "নিভাও")
                    peer.sendFlashlight(!turnOff)
                    val msg = if (isBengali) {
                        if (turnOff) "অন্য ফোনের ফ্লাশলাইট বন্ধ করে দিয়েছি।" else "অন্য ফোনের ফ্লাশলাইট অন করে দিয়েছি!"
                    } else {
                        if (turnOff) "Turned OFF flashlight on the remote phone." else "Turned ON flashlight on the remote phone."
                    }
                    return OfflineReplyResult(msg, executedActionNote = "Remote Flashlight ${if (turnOff) "OFF" else "ON"}")
                }
                containsAny(lower, "youtube", "ইউটিউব") -> {
                    val songQuery = prompt
                        .replace(Regex("(?i)other phone|second phone|remote phone|youtube|play|open|search|on|in"), "")
                        .replace(Regex("অন্য ফোনে|সেকেন্ড ফোনে|দ্বিতীয় ফোনে|দ্বিতীয় ফোনে|ইউটিউবে|ইউটিউব|চালাও|খোলো|প্লে করো|সার্চ করো"), "")
                        .trim()
                    peer.sendPlayYouTube(songQuery)
                    val msg = if (isBengali) {
                        "অন্য ফোনে ইউটিউব${if (songQuery.isNotBlank()) " ('$songQuery')" else ""} চালু করছি!"
                    } else {
                        "Playing YouTube${if (songQuery.isNotBlank()) " '$songQuery'" else ""} on the connected phone."
                    }
                    return OfflineReplyResult(msg, executedActionNote = "Remote YouTube")
                }
                containsAny(lower, "call", "কল", "ফোন দাও", "ডায়াল", "ডায়াল") -> {
                    val callTarget = prompt
                        .replace(Regex("(?i)other phone|second phone|remote phone|call|dial|from|on"), "")
                        .replace(Regex("অন্য ফোনে|অন্য ফোন থেকে|সেকেন্ড ফোনে|সেকেন্ড ফোন থেকে|কল করো|ফোন দাও|কে|রে"), "")
                        .trim()
                    if (callTarget.isNotBlank()) {
                        peer.sendPlaceCall(callTarget)
                        val msg = if (isBengali) {
                            "অন্য ফোন থেকে '$callTarget'-কে কল দিচ্ছি।"
                        } else {
                            "Placing call to '$callTarget' from the connected phone."
                        }
                        return OfflineReplyResult(msg, executedActionNote = "Remote Call: $callTarget")
                    }
                }
                containsAny(lower, "profile", "প্রোফাইল", "ডাটা", "data", "transfer", "ট্রান্সফার", "পাঠাও", "sync") -> {
                    peer.sendProfileTransfer(profile ?: PersonalProfileJson(), includeApiKeysAndSettings = false)
                    val msg = if (isBengali) {
                        "আপনার প্রোফাইল ও রুটিন JSON ব্লুটুথে অন্য ফোনে পাঠিয়ে দিয়েছি!"
                    } else {
                        "Transferred your Personal Profile JSON to the connected phone over Bluetooth."
                    }
                    return OfflineReplyResult(msg, executedActionNote = "Transferred Profile JSON")
                }
            }
        }

        // 0b. One-Tap Smart Combo Scenes (Sleep, Movie, Morning, Work, & Custom Scenes)
        if (appContext != null) {
            val sceneEngine = MyraSceneEngine.getInstance(appContext)
            val builtInSceneId = when {
                containsAny(lower, "sleep mode", "স্লিপ মোড", "ঘুমানোর মোড", "গুড নাইট মোড", "রাতের মোড") -> "sleep_mode"
                containsAny(lower, "movie mode", "মুভি মোড", "সিনেমা মোড") -> "movie_mode"
                containsAny(lower, "morning mode", "morning wake", "মর্নিং মোড", "সকালের মোড") -> "morning_mode"
                containsAny(lower, "work mode", "focus mode", "ফোকাস মোড", "ওয়ার্ক মোড", "ওয়ার্ক মোড") -> "work_mode"
                else -> null
            }
            val matchedScene = if (builtInSceneId != null) {
                sceneEngine.findMatchingScene(builtInSceneId)
            } else if (containsAny(lower, "run scene", "activate scene", "scene ", "সিন চালাও", "মোড চালাও", "মোড অন")) {
                val cleaned = prompt
                    .replace(Regex("(?i)\\b(run|activate|start|enable|scene)\\b"), " ")
                    .replace(Regex("সিন চালাও|সিন|মোড চালাও|মোড অন করো|মোড অন|চালু করো"), " ")
                    .trim()
                if (cleaned.isNotBlank()) sceneEngine.findMatchingScene(cleaned) else null
            } else null

            if (matchedScene != null) {
                val note = sceneEngine.runScene(matchedScene.id)
                val msg = if (isBengali) {
                    "'${matchedScene.name}' সিনটি চালু করা হয়েছে! ($note)"
                } else {
                    note
                }
                return OfflineReplyResult(msg, executedActionNote = "Scene: ${matchedScene.name}")
            }

            // 0c. Floating Voice Bubble Overlay toggle
            if (containsAny(lower, "floating bubble", "voice bubble", "ফ্লোটিং বাবল", "ভাসমান বাবল", "বাবেল")) {
                val wantsStop = containsAny(lower, "off", "stop", "close", "hide", "disable", "বন্ধ", "অফ", "হাইড", "সরিয়ে")
                if (wantsStop) {
                    MyraFloatingBubbleService.stop(appContext)
                    val msg = if (isBengali) "ফ্লোটিং ভয়েস বাবল বন্ধ করেছি।" else "Floating Voice Bubble stopped."
                    return OfflineReplyResult(msg, executedActionNote = "Floating Bubble Stopped")
                } else {
                    val (ok, note) = MyraFloatingBubbleService.start(appContext)
                    val msg = if (ok) {
                        if (isBengali) "ফ্লোটিং ভয়েস বাবল চালু করা হয়েছে — এখন যেকোনো অ্যাপের উপর থেকে কথা বলতে পারবেন!" else note
                    } else {
                        if (isBengali) "ফ্লোটিং বাবল চালু করতে Settings -> Permissions থেকে 'Display over other apps' অনুমতি দিন।" else note
                    }
                    return OfflineReplyResult(msg, executedActionNote = if (ok) "Floating Bubble Started" else null)
                }
            }

            // 0d. Smart Notification Reader & Quick Inline Reply
            if (lower.startsWith("reply to notification") ||
                lower.startsWith("quick reply") ||
                lower.startsWith("নোটিফিকেশন রিপ্লাই") ||
                lower.startsWith("মেসেজে রিপ্লাই") ||
                lower.startsWith("মেসেজ রিপ্লাই") ||
                (containsAny(lower, "নোটিফিকেশনে", "মেসেজটার", "ওর মেসেজে") && containsAny(lower, "রিপ্লাই", "উত্তর দাও", "reply"))
            ) {
                val replyText = prompt
                    .replace(Regex("(?i)^(reply to notification|quick reply)\\s*:?\\s*"), "")
                    .replace(Regex("^(নোটিফিকেশন রিপ্লাই|মেসেজে রিপ্লাই|মেসেজ রিপ্লাই|নোটিফিকেশনে|মেসেজটার|ওর মেসেজে)\\s*(রিপ্লাই দাও|রিপ্লাই|উত্তর দাও)?\\s*:?\\s*"), "")
                    .trim()
                if (replyText.isNotBlank()) {
                    val (ok, note) = MyraNotificationListenerService.replyToNotification(appContext, null, replyText)
                    val msg = if (isBengali) {
                        if (ok) "নোটিফিকেশনে উত্তর পাঠানো হয়েছে: \"$replyText\"" else "রিপ্লাই পাঠানো যায়নি: $note"
                    } else {
                        note
                    }
                    return OfflineReplyResult(msg, executedActionNote = if (ok) "Replied to notification" else null)
                } else {
                    val ask = if (isBengali) "কী লিখে রিপ্লাই দিতে হবে বলুন?" else "What message should I reply with?"
                    return OfflineReplyResult(ask)
                }
            }

            if (containsAny(
                    lower,
                    "read notification", "read notifications", "read message", "read messages",
                    "unread message", "new notification", "নোটিফিকেশন পড়", "নোটিফিকেশন পড়",
                    "নতুন মেসেজ পড়", "নতুন মেসেজ পড়", "মেসেজ পড়", "মেসেজ পড়",
                    "শেষ মেসেজ", "কি মেসেজ আসলো", "কী মেসেজ আসলো", "কে মেসেজ দিয়েছে", "কে মেসেজ দিয়েছে"
                )
            ) {
                if (!MyraNotificationListenerService.isPermissionEnabled(appContext)) {
                    val msg = if (isBengali) {
                        "মেসেজ পড়ে শোনানোর জন্য Settings -> Permissions থেকে Notification Reader অনুমতি চালু করে দিন।"
                    } else {
                        "Enable Notification Reader in Settings -> Permissions so I can read incoming messages aloud."
                    }
                    return OfflineReplyResult(msg)
                }
                val summary = MyraNotificationListenerService.buildSummaryForSpeech(isBengali)
                return OfflineReplyResult(summary, executedActionNote = "Read Notifications")
            }
        }

        // Universal IR Blaster Voice/Chat Controls (TV, AC, Fan)
        if (irEngine != null) {
            if (containsAny(lower, "tv ", " tv", "টিভি", "television") || lower == "tv") {
                val savedTv = irEngine.getPreferredProfile(IrApplianceCategory.TV)
                val explicitBrand = when {
                    containsAny(lower, "samsung", "স্যামসাং") -> "samsung"
                    containsAny(lower, "lg", "এলজি") -> "lg"
                    containsAny(lower, "sony", "সনি") -> "sony"
                    containsAny(lower, "mi ", "xiaomi", "শাওমি", "redmi") -> "mi_xiaomi"
                    containsAny(lower, "tcl", "haier", "konka") -> "tcl_haier"
                    else -> null
                }
                val brand = explicitBrand ?: savedTv?.first ?: "universal_tv"
                val codeSet = if (explicitBrand == null) (savedTv?.second ?: 1) else 1
                val action = when {
                    containsAny(lower, "mute", "unmute", "মিউট") -> "mute"
                    containsAny(lower, "volume up", "vol up", "sound up", "ভলিউম বাড়া", "সাউন্ড বাড়া", "আওয়াজ বাড়া") -> "vol_up"
                    containsAny(lower, "volume down", "vol down", "sound down", "ভলিউম কমা", "সাউন্ড কমা", "আওয়াজ কমা") -> "vol_down"
                    containsAny(lower, "next channel", "channel up", "ch up", "পরের চ্যানেল", "চ্যানেল বাড়া") -> "ch_up"
                    containsAny(lower, "prev channel", "previous channel", "channel down", "ch down", "আগের চ্যানেল", "চ্যানেল কমা") -> "ch_down"
                    containsAny(lower, "source", "hdmi", "input", "সোর্স") -> "source"
                    else -> "power"
                }
                val res = irEngine.sendButtonCommand(IrApplianceCategory.TV, brand, action, codeSet = codeSet)
                val msg = if (isBengali) {
                    if (res.success) "টিভি রিমোট সিগন্যাল পাঠানো হয়েছে (${res.message})।"
                    else "টিভি রিমোট কাজ করেনি: ${res.message}"
                } else {
                    res.message
                }
                return OfflineReplyResult(msg, executedActionNote = if (res.success) res.message else null)
            }

            if (Regex("\\bac\\b").containsMatchIn(lower) || containsAny(lower, "এসি", "air conditioner", "aircon")) {
                val savedAc = irEngine.getPreferredProfile(IrApplianceCategory.AC)
                val explicitBrand = when {
                    containsAny(lower, "daikin", "ডাইকিন") -> "daikin"
                    containsAny(lower, "midea", "মিডিয়া") -> "midea"
                    containsAny(lower, "lg", "এলজি") -> "lg_ac"
                    containsAny(lower, "samsung", "স্যামসাং") -> "samsung_ac"
                    else -> null
                }
                val brand = explicitBrand ?: savedAc?.first ?: "gree_walton"
                val codeSet = if (explicitBrand == null) (savedAc?.second ?: 1) else 1
                val tempMatch = Regex("\\b(1[6-9]|2[0-9]|30)\\b").find(normalizedDigits)?.value?.toIntOrNull()
                val turnOff = containsAny(lower, "off", "বন্ধ", "অফ", "নিভাও") &&
                    !containsAny(lower, "on", "চালু", "অন")
                val temp = tempMatch ?: when {
                    containsAny(lower, "cold", "ঠান্ডা", "কমাও", "down") -> 20
                    containsAny(lower, "warm", "বাড়াও", "up") -> 26
                    else -> 24
                }
                val res = irEngine.sendAcState(
                    brandId = brand,
                    powerOn = !turnOff,
                    tempC = temp,
                    mode = "Cool",
                    fanSpeed = "Auto",
                    swing = containsAny(lower, "swing", "সুইং"),
                    codeSet = codeSet
                )
                val msg = if (isBengali) {
                    if (res.success) "এসি রিমোট সিগন্যাল পাঠানো হয়েছে (${res.message})।"
                    else "এসি রিমোট কাজ করেনি: ${res.message}"
                } else {
                    res.message
                }
                return OfflineReplyResult(msg, executedActionNote = if (res.success) res.message else null)
            }

            val isFanIr = (containsAny(lower, "ফ্যান", "পাখা") || Regex("\\bfan\\b").containsMatchIn(lower)) &&
                containsAny(lower, "on", "off", "speed", "oscillate", "swing", "চালু", "বন্ধ", "অফ", "অন", "বাড়া", "কমা", "স্পিড", "ঘোরা", "ir", "remote", "রিমোট")
            if (isFanIr) {
                val savedFan = irEngine.getPreferredProfile(IrApplianceCategory.FAN)
                val brand = savedFan?.first ?: "universal_fan"
                val codeSet = savedFan?.second ?: 1
                val action = when {
                    containsAny(lower, "speed up", "বাড়া", "বাড়াও", "স্পিড বাড়া") -> "speed_up"
                    containsAny(lower, "speed down", "কমা", "কমাও", "স্পিড কমা") -> "speed_down"
                    containsAny(lower, "oscillate", "swing", "ঘোরা") -> "oscillate"
                    else -> "power"
                }
                val res = irEngine.sendButtonCommand(IrApplianceCategory.FAN, brand, action, codeSet = codeSet)
                val msg = if (isBengali) {
                    if (res.success) "ফ্যান রিমোট সিগন্যাল পাঠানো হয়েছে (${res.message})।"
                    else "ফ্যান রিমোট কাজ করেনি: ${res.message}"
                } else {
                    res.message
                }
                return OfflineReplyResult(msg, executedActionNote = if (res.success) res.message else null)
            }
        }

        // Local Flashlight toggle
        if (containsAny(lower, "flashlight", "torch", "ফ্লাশলাইট", "ফ্ল্যাশলাইট", "টর্চলাইট", "টর্চ লাইট")) {
            val turnOff = containsAny(lower, "off", "বন্ধ", "অফ", "নিভাও")
            val ok = systemControl.setFlashlightEnabled(!turnOff)
            val msg = if (ok) {
                if (isBengali) {
                    if (turnOff) "ফ্লাশলাইট বন্ধ করেছি।" else "ফ্লাশলাইট অন করেছি!"
                } else {
                    if (turnOff) "Flashlight turned OFF." else "Flashlight turned ON."
                }
            } else {
                if (isBengali) "এই ডিভাইসে ফ্লাশলাইট কন্ট্রোল করা যায়নি।" else "Could not toggle flashlight on this device."
            }
            return OfflineReplyResult(msg, executedActionNote = if (ok) "Flashlight ${if (turnOff) "OFF" else "ON"}" else null)
        }

        // Instant Phone Media Volume Control (zero-latency, supports digits + Bengali number words + up/down)
        if (containsAny(lower, "volume", "ভলিউম", "সাউন্ড") && !containsAny(lower, "tv", "টিভি", "ac", "এসি")) {
            val pct = extractVolumePercentFromPrompt(normalizedDigits)
            val resolvedPct = when {
                pct != null -> pct
                containsAny(lower, "mute", "silent", "মিউট", "শূন্য", "জিরো", "একদম কম", "বন্ধ") -> 0
                containsAny(lower, "full", "max", "maximum", "সর্বোচ্চ", "ফুল", "একশো", "একশ") -> 100
                containsAny(lower, "half", "অর্ধেক", "হাফ") -> 50
                containsAny(lower, "up", "increase", "raise", "বাড়াও", "বাড়াও", "বাড়া", "বাড়া", "বেশি") -> {
                    val t = systemControl.readTelemetry(0.75f)
                    val cur = if (t.mediaMaxVolume > 0) (t.mediaVolume * 100) / t.mediaMaxVolume else 50
                    (cur + 15).coerceIn(0, 100)
                }
                containsAny(lower, "down", "decrease", "reduce", "lower", "কমাও", "কমা", "কম") -> {
                    val t = systemControl.readTelemetry(0.75f)
                    val cur = if (t.mediaMaxVolume > 0) (t.mediaVolume * 100) / t.mediaMaxVolume else 50
                    (cur - 15).coerceIn(0, 100)
                }
                else -> null
            }
            if (resolvedPct != null) {
                val clamped = resolvedPct.coerceIn(0, 100)
                systemControl.setMediaVolumePercent(clamped)
                val msg = if (isBengali) {
                    "ফোনের ভলিউম $clamped% করে দিয়েছি!"
                } else {
                    "Phone volume set to $clamped%."
                }
                return OfflineReplyResult(msg, executedActionNote = "Volume: $clamped%")
            }
        }

        // Instant Time / Date query
        if (containsAny(
                lower,
                "কয়টা বাজে", "কয়টা বাজে", "এখন কয়টা", "এখন কয়টা", "সময় কত", "সময় কত",
                "আজকে কয় তারিখ", "আজকে কয় তারিখ", "আজ কয় তারিখ", "আজ কয় তারিখ", "আজ কি বার", "আজ কী বার",
                "what time", "current time", "what's the time", "what date", "today's date"
            )
        ) {
            val now = Date()
            val timeStr = SimpleDateFormat("hh:mm a, EEEE, dd MMM yyyy", Locale.getDefault()).format(now)
            val msg = if (isBengali) "এখন সময় ও তারিখ: $timeStr।" else "Current date and time: $timeStr."
            return OfflineReplyResult(msg, executedActionNote = "Time & Date")
        }

        // Instant Battery status query
        if (containsAny(lower, "ব্যাটারি কত", "চার্জ কত", "ব্যাটারি পার্সেন্ট", "battery percentage", "battery level", "check battery")) {
            val t = systemControl.readTelemetry(0.75f)
            val msg = if (isBengali) {
                "ফোনে এখন ${t.batteryPercent}% চার্জ আছে (${if (t.isCharging) "চার্জ হচ্ছে" else "চার্জারে নেই"})।"
            } else {
                "Battery is at ${t.batteryPercent}% (${if (t.isCharging) "charging" else "on battery"})."
            }
            return OfflineReplyResult(msg, executedActionNote = "Battery ${t.batteryPercent}%")
        }

        // Instant Scroll Down / Up / Back via Accessibility (runs immediately on all AI engines)
        if (containsAny(
                lower,
                "scroll down", "swipe down", "স্ক্রল ডাউন", "স্ক্রোল ডাউন", "স্কুল ডাউন",
                "নিচে স্ক্রল", "নিচে স্ক্রোল", "নিচের দিকে স্ক্রল", "নিচের দিকে স্ক্রোল",
                "নিচে যাও", "নিচে নামো", "নিচে নামাও", "নিচের দিকে যাও", "আরো নিচে", "আরও নিচে", "একটু নিচে"
            )
        ) {
            val ok = MyraAccessibilityService.swipeDirection("up")
            val msg = if (ok) {
                if (isBengali) "নিচে স্ক্রল করেছি।" else "Scrolled down."
            } else {
                if (isBengali) "অন্য অ্যাপে স্ক্রল করতে Settings -> Permissions থেকে MYRA Screen Reader চালু করুন।" else "Enable MYRA Accessibility Service in Permissions to scroll apps."
            }
            return OfflineReplyResult(msg, executedActionNote = if (ok) "Scrolled down" else null)
        }

        if (containsAny(
                lower,
                "scroll up", "swipe up", "স্ক্রল আপ", "স্ক্রোল আপ", "স্কুল আপ",
                "উপরে স্ক্রল", "উপরে স্ক্রোল", "উপরের দিকে স্ক্রল", "উপরের দিকে স্ক্রোল",
                "উপরে যাও", "উপরে ওঠো", "উপরে উঠো", "উপরে ওঠাও", "উপরের দিকে যাও", "একটু উপরে"
            )
        ) {
            val ok = MyraAccessibilityService.swipeDirection("down")
            val msg = if (ok) {
                if (isBengali) "উপরে স্ক্রল করেছি।" else "Scrolled up."
            } else {
                if (isBengali) "অন্য অ্যাপে স্ক্রল করতে Settings -> Permissions থেকে MYRA Screen Reader চালু করুন।" else "Enable MYRA Accessibility Service in Permissions to scroll apps."
            }
            return OfflineReplyResult(msg, executedActionNote = if (ok) "Scrolled up" else null)
        }

        // Instant Media Playback Control (Pause/Stop/Resume/Next/Previous YouTube or Music)
        if (!containsAny(lower, "camera", "ক্যামেরা", "screen share", "স্ক্রিন শেয়ার", "স্ক্রিন শেয়ার", "flashlight", "টর্চ")) {
            when {
                containsAny(
                    lower,
                    "pause video", "stop video", "pause music", "stop music", "pause song", "stop song",
                    "pause youtube", "stop youtube", "pause playback", "stop playback",
                    "ভিডিও থামাও", "ভিডিও পজ", "ভিডিও বন্ধ", "গান থামাও", "গান পজ", "গান বন্ধ",
                    "মিউজিক থামাও", "মিউজিক পজ", "মিউজিক বন্ধ", "পজ করো", "পজ কর"
                ) -> {
                    systemControl.controlMediaPlayback("pause")
                    val msg = if (isBengali) "ভিডিও বা গান থামিয়ে দিয়েছি।" else "Paused playback."
                    return OfflineReplyResult(msg, executedActionNote = "Media Paused")
                }
                containsAny(
                    lower,
                    "resume video", "resume music", "resume song", "resume playback",
                    "আবার চালাও", "রিজিউম করো", "রিজিউম কর", "পুনরায় চালাও", "পুনরায় চালাও", "ভিডিও চালু করো"
                ) -> {
                    systemControl.controlMediaPlayback("play")
                    val msg = if (isBengali) "আবার চালু করে দিয়েছি।" else "Resumed playback."
                    return OfflineReplyResult(msg, executedActionNote = "Media Resumed")
                }
                containsAny(
                    lower,
                    "next video", "next song", "next track", "skip song", "skip video",
                    "পরের গান", "পরের ভিডিও", "নেক্সট গান", "নেক্সট ভিডিও"
                ) -> {
                    systemControl.controlMediaPlayback("next")
                    val msg = if (isBengali) "পরের গানে যাচ্ছি।" else "Skipped to next track."
                    return OfflineReplyResult(msg, executedActionNote = "Next Track")
                }
                containsAny(
                    lower,
                    "previous video", "previous song", "prev song", "last song",
                    "আগের গান", "আগের ভিডিও"
                ) -> {
                    systemControl.controlMediaPlayback("previous")
                    val msg = if (isBengali) "আগের গানে ফিরে যাচ্ছি।" else "Going back to previous track."
                    return OfflineReplyResult(msg, executedActionNote = "Previous Track")
                }
            }
        }

        if (containsAny(lower, "go back", "navigate back", "পেছনে যাও", "ব্যাকে যাও", "ব্যাক করো", "আগের পেজে")) {
            val ok = MyraAccessibilityService.runGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            val msg = if (ok) {
                if (isBengali) "পেছনে যাচ্ছি।" else "Going back."
            } else {
                if (isBengali) "ব্যাক নেভিগেশনের জন্য MYRA Screen Reader চালু রাখুন।" else "Enable MYRA Accessibility Service to navigate back."
            }
            return OfflineReplyResult(msg, executedActionNote = if (ok) "Navigated Back" else null)
        }

        // Home screen / Exit current app command
        if (containsAny(lower, "home screen", "go home", "হোম স্ক্রিন", "হোম পেজ", "হোমে যাও", "এটা থেকে বের হও", "বের হয়ে যাও", "বের হয়ে যাও", "অ্যাপ থেকে বের")) {
            val ok = MyraAccessibilityService.runGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
            val msg = if (ok) {
                if (isBengali) "হোম স্ক্রিনে চলে এসেছি!" else "Going to the home screen now."
            } else {
                if (isBengali) "হোম স্ক্রিনে যেতে Settings -> Permissions থেকে MYRA Screen Reader চালু করে দিন।" else "Please enable MYRA Screen Reader Accessibility Service in Permissions to go Home."
            }
            return OfflineReplyResult(msg, executedActionNote = if (ok) "Navigated Home" else null)
        }

        // Bring MYRA back to foreground
        if (containsAny(lower, "myra", "মায়রা", "মায়রা", "মাইরা", "মেরা", "lia", "লিয়া", "লিয়া") &&
            containsAny(lower, "open", "ওপেন", "খোলো", "চালু", "ফিরে", "যাও", "আসো")
        ) {
            val ok = systemControl.launchAppByNameOrPackage(assistantName)
            val msg = if (isBengali) {
                "$assistantName অ্যাপটি খুলছি। আমি আপনার জন্য তৈরি!"
            } else {
                "Opening $assistantName for you now."
            }
            return OfflineReplyResult(msg, executedActionNote = if (ok) "Opened $assistantName" else null)
        }

        // Fast End-to-End Facebook Auto-Post (handles verbatim post requests instantly; delegates AI-composed requests to Gemini)
        if (containsAny(lower, "facebook", "ফেসবুক", "ফেসবুকে", "ফেসবুকের") &&
            containsAny(lower, "post", "পোস্ট", "স্ট্যাটাস", "লিখে দাও", "লিখে দে", "লিখো", "শেয়ার", "শেয়ার")
        ) {
            val isAiComposePost = containsAny(
                lower,
                "একটা ভালো", "ভালো একটা", "সুন্দর একটা", "নতুন একটা", "যেকোনো একটা", "কিছু একটা",
                "নিজে থেকে", "বানিয়ে", "বানাও", "তৈরি করে", "write a nice", "write something", "generate", "create a status"
            ) && !prompt.contains(":") && !prompt.contains("\"")
            if (!isAiComposePost) {
                val postText = extractFacebookPostText(prompt)
                if (postText.isNotBlank()) {
                    val note = systemControl.automateFacebookPost(postText)
                    return OfflineReplyResult(note, executedActionNote = note)
                } else {
                    val askMsg = if (isBengali) {
                        "ফেসবুকে কী লিখে পোস্ট করতে হবে তা বলুন, আমি এখনই পোস্ট করে দিচ্ছি।"
                    } else {
                        "Tell me what you want to post on Facebook and I'll post it right away."
                    }
                    return OfflineReplyResult(askMsg)
                }
            }
        }

        // Fast End-to-End WhatsApp Call, Video Call, or Message Automation
        if (containsAny(lower, "whatsapp", "হোয়াটসঅ্যাপ", "হোয়াটসঅ্যাপ", "ওয়াটসঅ্যাপ", "ওয়াটসঅ্যাপ")) {
            val wantsVideoCall = containsAny(lower, "video call", "ভিডিও কল")
            val wantsVoiceCall = !wantsVideoCall && containsAny(lower, "call", "কল", "ফোন দাও", "ফোন কর", "ডায়াল", "ডায়াল")
            val wantsMessage = containsAny(
                lower,
                "message", "msg", "text", "send",
                "মেসেজ", "ম্যাসেজ", "বার্তা", "এসএমএস", "পাঠাও", "পাঠিয়ে", "পাঠিয়ে",
                "লিখে", "লিখো", "বলো", "বলে দাও", "জানাও", "জানিয়ে", "জানিয়ে", "দিন"
            )

            if (wantsVideoCall || wantsVoiceCall) {
                val contact = extractWhatsAppContactForCall(prompt)
                if (contact.isNotBlank()) {
                    val note = systemControl.automateWhatsApp(
                        contactQuery = contact,
                        makeVoiceCall = wantsVoiceCall,
                        makeVideoCall = wantsVideoCall
                    )
                    val msg = if (isBengali) {
                        if (wantsVideoCall) "হোয়াটসঅ্যাপে $contact-কে ভিডিও কল দিচ্ছি।" else "হোয়াটসঅ্যাপে $contact-কে কল দিচ্ছি।"
                    } else {
                        note
                    }
                    return OfflineReplyResult(msg, executedActionNote = note)
                }
            }

            if (wantsMessage) {
                val (contact, body) = extractWhatsAppContactAndMessage(prompt)
                if (contact.isNotBlank()) {
                    val note = systemControl.automateWhatsApp(
                        contactQuery = contact,
                        messageBody = body
                    )
                    val msg = if (isBengali) {
                        if (body.isNotBlank()) {
                            note
                        } else {
                            "হোয়াটসঅ্যাপে $contact-এর চ্যাট খুলে দিয়েছি। কী মেসেজ পাঠাতে হবে বলুন?"
                        }
                    } else {
                        note
                    }
                    return OfflineReplyResult(msg, executedActionNote = note)
                }
            }

            if (containsAny(lower, "open", "ওপেন", "খোলো", "যাও", "চালু")) {
                val ok = systemControl.launchAppByNameOrPackage("whatsapp")
                val msg = if (ok) {
                    if (isBengali) "হোয়াটসঅ্যাপ খুলে দিয়েছি!" else "Opening WhatsApp for you."
                } else {
                    if (isBengali) "ডিভাইসে হোয়াটসঅ্যাপ খুঁজে পাইনি।" else "WhatsApp is not installed on this device."
                }
                return OfflineReplyResult(msg, executedActionNote = if (ok) "Opened WhatsApp" else null)
            }
        }

        // Phone / Dialer command
        if (containsAny(
                lower,
                "phone call", "open phone", "dialer",
                "ফোন কল", "ফোন অ্যাপ", "ফোন স্ক্রিন", "ফোনে যাও", "ফোন কলে যাও", "ফোন খোলো", "ফোন ওপেন", "ডায়ালার", "ডায়ালার"
            )
        ) {
            val ok = systemControl.launchAppByNameOrPackage("phone")
            val msg = if (ok) {
                if (isBengali) "ফোন অ্যাপ খুলছি।" else "Opening the Phone app now."
            } else {
                if (isBengali) "ফোন অ্যাপ খুলতে পারিনি।" else "Couldn't open the Phone app."
            }
            return OfflineReplyResult(msg, executedActionNote = if (ok) "Opened Phone" else null)
        }

        // YouTube search / play / open commands (instant across Gemini, Groq, OpenRouter, & Offline)
        val hasDirectMediaSearchIntent = containsAny(
            lower,
            "গান", "সং", "মিউজিক", "গজল", "নাটক", "ভিডিও", "ওয়াজ", "ওয়াজ", "তিলাওয়াত", "তিলাওয়াত",
            "কমেডি", "মুভি", "কার্টুন", "রিলস", "শর্টস", "song", "video", "music", "gan", "trailer", "shorts"
        ) && containsAny(
            lower,
            "search", "সার্চ", "খোঁজো", "খুঁজে", "play", "প্লে", "বাজাও", "বাজাবা", "বাজাবে", "চালাও",
            "চালাবা", "চালাবে", "শোনাও", "শোনাবা", "শোনাবে", "শোনান", "শুনবো", "শুনতে চাই", "দেখাবা", "karo", "koro"
        )
        if (containsAny(lower, "youtube", "ইউটিউব") || hasDirectMediaSearchIntent) {
            val wantsSearchOrPlay = containsAny(
                lower,
                "গান", "সং", "মিউজিক", "গজল", "নাটক", "ওয়াজ", "ওয়াজ", "কমেডি", "মুভি",
                "song", "video", "music", "search", "সার্চ", "খোঁজো", "খুঁজে",
                "play", "প্লে", "বাজাও", "বাজাবা", "বাজাবে", "চালাও", "চালাবা", "চালাবে",
                "শোনাও", "শোনাবা", "শোনাবে", "শোনান", "শুনবো", "শুনতে", "নাম", "gan", "karo", "koro"
            )
            if (!wantsSearchOrPlay && containsAny(lower, "open", "ওপেন", "খোলো", "খুলতে", "খুলে", "যাও", "চালু", "ঢুক", "ঢোকা")) {
                val ok = systemControl.launchAppByNameOrPackage("youtube")
                val msg = if (ok) {
                    if (isBengali) "ইউটিউব খুলে দিয়েছি!" else "Opening YouTube for you."
                } else {
                    if (isBengali) "ইউটিউব খুঁজে পাইনি।" else "YouTube could not be opened."
                }
                return OfflineReplyResult(msg, executedActionNote = if (ok) "ইউটিউব খোলা হয়েছে" else null)
            }
            if (wantsSearchOrPlay) {
                val rawQuery = extractYouTubeQuery(prompt)
                val query = if (rawQuery.isBlank() && containsAny(lower, "গান", "song", "music", "মিউজিক", "gan")) {
                    "বাংলা হিট গান"
                } else {
                    rawQuery
                }
                val autoPlay = containsAny(
                    lower,
                    "play", "প্লে", "চালাও", "চালাবা", "চালাবে", "বাজাও", "বাজাবা", "বাজাবে",
                    "শোনাও", "শোনাবা", "শোনাবে", "শোনান", "শুনবো", "শুনতে"
                ) && !containsAny(lower, "search", "সার্চ", "খোঁজো")
                if (autoPlay && MyraAccessibilityService.isConnected.value) {
                    val note = systemControl.automateYouTubeSearchScrollAndPlay(
                        query = query.ifBlank { "বাংলা গান" },
                        scrollDownSteps = 0,
                        autoPlay = true
                    )
                    val msg = if (isBengali) {
                        "ইউটিউবে '${query.ifBlank { "সুন্দর গান" }}' প্লে করে দিচ্ছি!"
                    } else {
                        note
                    }
                    return OfflineReplyResult(msg, executedActionNote = if (isBengali) "ইউটিউব প্লে: $query" else note)
                } else {
                    systemControl.openYouTubeSearch(query)
                    val msg = if (isBengali) {
                        if (query.isNotBlank()) "ইউটিউবে '$query' চালু করেছি!" else "ইউটিউব খুলছি।"
                    } else {
                        if (query.isNotBlank()) "Searching YouTube for '$query'." else "Opened YouTube."
                    }
                    return OfflineReplyResult(msg, executedActionNote = "YouTube Search: ${query.ifBlank { "Home" }}")
                }
            }
        }

        // Fast Natural App Launcher (Instagram, Facebook, Settings, Messenger, Telegram, Chrome, Gmail, Maps, etc.)
        if (containsAny(lower, "open", "launch", "ওপেন", "খোলো", "খুলতে", "খুলে দাও", "খুলে", "চালু করো", "চালু কর")) {
            val targetApp = detectRequestedAppName(prompt)
            if (targetApp != null) {
                val ok = systemControl.launchAppByNameOrPackage(targetApp)
                if (ok) {
                    val msg = if (isBengali) {
                        "আমি আপনার জন্য $targetApp খুলে দিয়েছি, দেখে নিন!"
                    } else {
                        "Opened $targetApp for you."
                    }
                    return OfflineReplyResult(msg, executedActionNote = "Opened $targetApp")
                }
            }
        }

        // Ordinal content item click on active screen (1st, 2nd, 3rd, 4th item — skips Sponsored ads!)
        val hasItemTargetNoun = containsAny(
            lower,
            "গান", "ভিডিও", "আইটেম", "লিংক", "টা", "টি", "নম্বর", "প্লে", "ক্লিক", "চালাও",
            "song", "video", "item", "result", "link", "one", "play", "click", "open", "tap"
        )
        if (hasItemTargetNoun && !containsAny(lower, "ফোন", "phone")) {
            val ordinal = when {
                containsAny(lower, "প্রথম", "১ম", "1st", "first", "সবার উপরে", "সবার উপরের", "টপ ") ||
                    Regex("\\b1\\s*নম্বর").containsMatchIn(normalizedDigits) -> 1
                containsAny(lower, "দ্বিতীয়", "দ্বিতীয়", "২য়", "২য়", "2nd", "second") ||
                    Regex("\\b2\\s*নম্বর").containsMatchIn(normalizedDigits) -> 2
                containsAny(lower, "তৃতীয়", "তৃতীয়", "৩য়", "৩য়", "3rd", "third") ||
                    Regex("\\b3\\s*নম্বর").containsMatchIn(normalizedDigits) -> 3
                containsAny(lower, "চতুর্থ", "৪র্থ", "4th", "fourth") ||
                    Regex("\\b4\\s*নম্বর").containsMatchIn(normalizedDigits) -> 4
                else -> null
            }
            if (ordinal != null) {
                if (!MyraAccessibilityService.isConnected.value) {
                    val msg = if (isBengali) {
                        "স্ক্রিনের ভিডিও বা বাটনে ক্লিক করতে Settings -> Permissions থেকে MYRA Screen Reader চালু করুন।"
                    } else {
                        "Enable MYRA Screen Reader in Permissions to click items on screen."
                    }
                    return OfflineReplyResult(msg)
                }
                val ok = MyraAccessibilityService.clickNthContentItem(ordinal)
                val msg = if (ok) {
                    if (isBengali) "$ordinal নম্বর আইটেমটি ক্লিক করে প্লে করছি!" else "Tapped item #$ordinal on your screen."
                } else {
                    if (isBengali) "স্ক্রিনে $ordinal নম্বর ক্লিকযোগ্য আইটেম খুঁজে পাওয়া যায়নি।" else "Couldn't find item #$ordinal on this screen."
                }
                return OfflineReplyResult(msg, executedActionNote = if (ok) "Clicked item #$ordinal" else null)
            }
        }

        // Explicit click / tap / play visible element on screen (without "youtube" search)
        val isExplicitUiClick = containsAny(lower, "click ", "tap ", "ক্লিক", "ট্যাপ", "চাপো") ||
            (containsAny(lower, "প্লে করো", "play ") && containsAny(lower, "স্ক্রিন", "ওটা", "ওটাই", "এটা", "গানটি", "ভিডিওটি", "2.0", "mashup"))
        if (isExplicitUiClick && MyraAccessibilityService.isConnected.value) {
            val targetLabel = prompt
                .replace(Regex("(?i)\\b(click|tap|press|play|open|the|on|this|that|screen)\\b"), " ")
                .replace(Regex("স্ক্রিনে|যে|আছে|ওটা|ওটাই|এটা|গানটি|ভিডিওটি|বাটন|বাটনে|এ ক্লিক করো|তে ক্লিক করো|ক্লিক করো|ক্লিক কর|ক্লিক|ট্যাপ করো|ট্যাপ|চাপো|প্লে করো|প্লে"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (targetLabel.isNotBlank()) {
                val ok = MyraAccessibilityService.clickElementFuzzy(targetLabel)
                val msg = if (ok) {
                    if (isBengali) "'$targetLabel' এ ক্লিক করেছি!" else "Tapped '$targetLabel'."
                } else {
                    if (isBengali) "স্ক্রিনে '$targetLabel' খুঁজে পাওয়া যায়নি।" else "Could not find '$targetLabel' on the current screen."
                }
                return OfflineReplyResult(msg, executedActionNote = if (ok) "Tapped '$targetLabel'" else null)
            }
        }

        return null
    }

    private fun detectRequestedAppName(prompt: String): String? {
        val lower = prompt.lowercase(Locale.ROOT)
        val aliases = listOf(
            "instagram" to listOf("instagram", "ইনস্টাগ্রাম", "ইন্সটাগ্রাম", "ইনস্টা", "ইন্সটা"),
            "Facebook" to listOf("facebook", "ফেসবুক", "fb "),
            "Messenger" to listOf("messenger", "মেসেঞ্জার"),
            "Settings" to listOf("settings", "setting", "সেটিংস", "সেটিং"),
            "YouTube" to listOf("youtube", "ইউটিউব"),
            "WhatsApp" to listOf("whatsapp", "হোয়াটসঅ্যাপ", "হোয়াটসঅ্যাপ", "ওয়াটসঅ্যাপ", "ওয়াটসঅ্যাপ"),
            "Telegram" to listOf("telegram", "টেলিগ্রাম"),
            "TikTok" to listOf("tiktok", "টিকটক"),
            "Chrome" to listOf("chrome", "ক্রোম"),
            "Gmail" to listOf("gmail", "জিমেইল"),
            "Maps" to listOf("maps", "ম্যাপস", "ম্যাপ"),
            "Play Store" to listOf("play store", "প্লে স্টোর"),
            "Spotify" to listOf("spotify", "স্পটিফাই"),
            "Camera" to listOf("camera", "ক্যামেরা"),
            "Gallery" to listOf("gallery", "photos", "গ্যালারি"),
            "Calculator" to listOf("calculator", "ক্যালকুলেটর"),
            "Clock" to listOf("clock", "ঘড়ি", "ঘড়ি", "ক্লক"),
            "Files" to listOf("files", "ফাইলস", "ফাইল"),
            "Contacts" to listOf("contacts", "কন্টাক্টস", "কন্টাক্ট"),
            "Messages" to listOf("messages", "মেসেজ অ্যাপ")
        )
        // Pick the app alias whose match occurs LAST (closest to "ওপেন করে দাও" / "খোলো" in "Instagram boring, open Facebook")
        var bestApp: String? = null
        var bestIdx = -1
        for ((canonical, keys) in aliases) {
            for (k in keys) {
                val idx = lower.lastIndexOf(k)
                if (idx > bestIdx) {
                    bestIdx = idx
                    bestApp = canonical
                }
            }
        }
        if (bestApp != null) return bestApp

        // Try extracting the noun right before/after open keywords against installed app labels
        val afterOpen = Regex("(?i)\\b(?:open|launch)\\s+([a-z0-9\\s]{2,24})").find(prompt)?.groupValues?.getOrNull(1)?.trim()
        if (!afterOpen.isNullOrBlank()) {
            val hit = systemControl.listLaunchableApps().firstOrNull {
                it.label.contains(afterOpen, ignoreCase = true) || afterOpen.contains(it.label, ignoreCase = true)
            }
            if (hit != null) return hit.label
        }
        return null
    }

    private fun extractWhatsAppContactForCall(prompt: String): String {
        val cleaned = prompt
            .replace(Regex("(?i)\\b(whatsapp|on|in|to|go|call|voice|video|audio|please|hey|myra|ok|okay)\\b"), " ")
            .replace(
                Regex("তুমি|একটা কাজ করো|একটা|কাজ করো|ওকে|আচ্ছা|হোয়াটসঅ্যাপে|হোয়াটসঅ্যাপ|হোয়াটসঅ্যাপে|হোয়াটসঅ্যাপ|ওয়াটসঅ্যাপে|ওয়াটসঅ্যাপ|ওয়াটসঅ্যাপে|ওয়াটসঅ্যাপ|গিয়ে|গিয়ে|যাও|যেয়ে|ভয়েস|ভিডিও|কল দাও|কল করো|কল দে|কল|ফোন দাও|ফোন করো|দাও|করো|তো|আমাকে|একটু"),
                " "
            )
            .replace(Regex("[,।!?]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return cleaned
            .split(" ")
            .firstOrNull { it.isNotBlank() }
            ?.replace(Regex("(কে|রে|তে)$"), "")
            ?.trim()
            .orEmpty()
    }

    private fun extractFacebookPostText(prompt: String): String {
        val quoted = Regex("[\"'“”]([^\"'“”]{2,400})[\"'“”]").find(prompt)?.groupValues?.getOrNull(1)?.trim()
        if (!quoted.isNullOrBlank()) return quoted

        val triggerSplit = Regex(
            "(?i)(?:পোস্ট\\s*(?:করে\\s*দাও|করে\\s*দে|করো|কর|দাও|দিন)|স্ট্যাটাস\\s*(?:করে\\s*দাও|দাও|করো|দিন)|লিখে\\s*(?:পোস্ট\\s*করো|পোস্ট\\s*দাও|দাও|দে)|post\\s*(?:on|to)?\\s*(?:my\\s*)?(?:facebook|fb)?\\s*(?:saying|that|:)?|ফেসবুকে\\s*পোস্ট\\s*(?:করো|দাও)?|:)"
        )
        val parts = triggerSplit.split(prompt, limit = 2)
        if (parts.size >= 2) {
            val candidate = parts[1]
                .replace(Regex("^(?:যে|বলে|লিখে|এইটা|এটা|saying|that|,|:)+\\s*"), "")
                .replace(Regex("\\s*(?:বলে|লিখে)?\\s*(?:ফেসবুকে\\s*)?(?:পোস্ট\\s*(?:করে\\s*দাও|করো|দাও|দিন)|করে\\s*দাও)[।!]*$"), "")
                .trim()
            if (candidate.isNotBlank()) return candidate
        }
        val beforeTrigger = parts.getOrNull(0).orEmpty()
            .replace(Regex("(?i)\\b(facebook|fb|on|in|to|my|post|status|please|hey|myra)\\b"), " ")
            .replace(
                Regex("তুমি|একটা কাজ করো|আচ্ছা|ওকে|আমার|ফেসবুকে|ফেসবুক|পোস্ট|স্ট্যাটাস|লিখে|বলে|করে|দাও|করো|একটা|একটি"),
                " "
            )
            .replace(Regex("\\s+"), " ")
            .trim()
        return beforeTrigger
    }

    private fun extractWhatsAppContactAndMessage(prompt: String): Pair<String, String> {
        val normalizedPrompt = normalizeBengaliDigits(prompt).trim()
        val msgSplit = Regex(
            "(?i)(?:(?:একটা|একটি)\\s*(?:মেসেজ|ম্যাসেজ|বার্তা)\\s*(?:পাঠিয়ে\\s*দাও|পাঠিয়ে\\s*দাও|দাও|পাঠাও|করো|করে\\s*দাও|কর|দিন|লিখো|লিখে\\s*দাও)|(?:মেসেজ|ম্যাসেজ|বার্তা|এসএমএস)\\s*(?:পাঠিয়ে\\s*দাও|পাঠিয়ে\\s*দাও|দাও|পাঠাও|করো|করে\\s*দাও|কর|দিন|লিখো|লিখে\\s*দাও)|(?:পাঠিয়ে\\s*দাও|পাঠিয়ে\\s*দাও|লিখে\\s*দাও|লিখে\\s*পাঠাও|জানিয়ে\\s*দাও|জানিয়ে\\s*দাও|বলে\\s*দাও|বলো|পাঠাও|লিখো|জানাও)|(?:send\\s*(?:a\\s*)?(?:message|msg|text)\\s*(?:saying|that|:)?|(?:message|msg|text)\\s*(?:saying|that|:)?|saying|tell\\s+(?:him|her|them)))"
        ).split(normalizedPrompt, limit = 2)

        val leftPart = msgSplit.getOrNull(0).orEmpty()
        var rawBody = msgSplit.getOrNull(1).orEmpty()
            .replace(Regex("^(?:তো|যে|বলে|লিখে|saying|that|:|,)+\\s*"), "")
            .trim()

        fun cleanContactSegment(seg: String): String {
            val phoneHit = Regex("(\\+?\\d[\\d\\s\\-]{5,15}\\d)").find(seg)?.groupValues?.getOrNull(1)
            if (!phoneHit.isNullOrBlank()) {
                return phoneHit.filter { it.isDigit() || it == '+' }
            }
            val cleaned = seg
                .replace(Regex("(?i)\\b(whatsapp|on|in|to|go|send|a|an|the|please|ok|okay|number|contact)\\b"), " ")
                .replace(
                    Regex("তুমি|একটা কাজ করো|একটা|একটি|কাজ করো|যেন|ওকে|আচ্ছা|আমার|কন্টাক্টে|কন্টাক্ট|নামের|এই|সেই|হোয়াটসঅ্যাপে|হোয়াটসঅ্যাপ|হোয়াটসঅ্যাপে|হোয়াটসঅ্যাপ|ওয়াটসঅ্যাপে|ওয়াটসঅ্যাপ|ওয়াটসঅ্যাপে|ওয়াটসঅ্যাপ|নাম্বারে|নম্বরে|নাম্বার|নম্বর|কাছে|গিয়ে|গিয়ে|যাও|তো|আমাকে|দিয়ে|দিয়ে|করে|দাও|ভাইকে|আপুর"),
                    " "
                )
                .replace(Regex("[,।!?]+"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            val candidate = cleaned
                .split(" ")
                .filter { it.isNotBlank() }
                .takeLast(2)
                .joinToString(" ")
                .replace(Regex("(কে|রে|তে)$"), "")
                .let { word ->
                    if (word.length > 3 && (word.endsWith("ের") || word.endsWith("র"))) {
                        word.replace(Regex("(?:ের|র)$"), "")
                    } else word
                }
                .trim()
            return candidate
        }

        var contact = cleanContactSegment(leftPart)

        // Handle reversed phrasing: "হোয়াটসঅ্যাপে মেসেজ দাও ০১৭১২৩৪৫৬৭৮ নাম্বারে হাই" or "send WhatsApp message to Rahim Hello"
        if (contact.isBlank() && rawBody.isNotBlank()) {
            val phoneFirst = Regex("^(\\+?\\d[\\d\\s\\-]{5,15}\\d)\\s*(?:এই\\s*)?(?:নাম্বারে|নম্বরে|এ|তে)?\\s*(.+)$")
                .find(rawBody)
            if (phoneFirst != null) {
                contact = phoneFirst.groupValues[1].filter { it.isDigit() || it == '+' }
                rawBody = phoneFirst.groupValues[2]
                    .replace(Regex("^(?:যে|বলে|লিখে|:|,)+\\s*"), "")
                    .trim()
            } else {
                val nameFirst = Regex("^(?:to\\s+)?(\\S+?(?:কে|রে|ের\\s+নাম্বারে|ের\\s+নম্বরে|ের\\s+কাছে)|to\\s+[A-Za-z0-9\\s]{2,20})\\s+(.+)$", RegexOption.IGNORE_CASE)
                    .find(rawBody)
                if (nameFirst != null) {
                    contact = cleanContactSegment(nameFirst.groupValues[1])
                    rawBody = nameFirst.groupValues[2]
                        .replace(Regex("^(?:যে|বলে|লিখে|saying|:|,)+\\s*"), "")
                        .trim()
                }
            }
        }
        return contact to rawBody
    }

    private fun extractYouTubeQuery(prompt: String): String {
        val explicitNameMatch = Regex("(?:নাম|titled|called|name)\\s+(.+)$", RegexOption.IGNORE_CASE).find(prompt)
        if (explicitNameMatch != null) {
            val candidate = explicitNameMatch.groupValues[1]
                .replace(Regex("(?:তো|একটু|দাও|করো|বাজাও|বাজাবা|চালাও|চালাবা|শোনাও|শোনাবা|প্লে করো|প্লে|[।!?]+)$"), "")
                .trim()
            if (candidate.isNotBlank()) return candidate
        }
        val cleaned = prompt
            .replace(Regex("(?i)\\b(youtube|search|play|open|for|on|in|a|an|the|please|ok|okay|named|karo|koro|dao|accha|acha|asa|egani|ekhane|ekhon|dekhao|dekhaw|nova|myra|song)\\b"), " ")
            .replace(
                Regex("ওকে|আচ্ছা|তুমি|নোভা|মায়রা|মায়রা|মাইরা|এখানে|এখন|আজকে|আজ|আগামীকাল|একটা কাজ করো|কাজ করো|ইউটিউবে|ইউটিউব|ঢুকে|প্রবেশ করে|সার্চ করো|সার্চ কর|সার্চ|খুঁজে দাও|খুঁজে|খোঁজো|প্লে করো|প্লে কর|প্লে|চালাও|চালাবা|চালাবে|বাজাও|বাজাবা|বাজাবে|শোনাও|শোনাবা|শোনাবে|শোনান|শুনবো|শুনতে চাই|দেখাও|দেখাবা|দেখো|দেখি|খোলো|খুলে|একটা|একটি|একটি গান|একটা গান|গানটি|গানটা|গান|ভিডিওটি|ভিডিওটা|ভিডিও|ভালো|সুন্দর|নতুন|নাম|দাও|করো|কর|তো|আমাকে|একটু|গিয়ে|গিয়ে|যেয়ে|যেয়ে"),
                " "
            )
            .replace(Regex("(\\S+)ের\\b"), "$1")
            .replace(Regex("[,।!?]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return cleaned
    }

    private fun extractVolumePercentFromPrompt(normalizedLower: String): Int? {
        Regex("\\d+").find(normalizedLower)?.value?.toIntOrNull()?.let { return it }
        val wordToPct = listOf(
            "পঁচিশ" to 25,
            "পঁয়ত্রিশ" to 35,
            "পঁয়ত্রিশ" to 35,
            "পনেরো" to 15,
            "পনের" to 15,
            "পঞ্চাশ" to 50,
            "চল্লিশ" to 40,
            "সত্তর" to 70,
            "নব্বই" to 90,
            "একশো" to 100,
            "একশ" to 100,
            "ত্রিশ" to 30,
            "কুড়ি" to 20,
            "কুড়ি" to 20,
            "ষাট" to 60,
            "আশি" to 80,
            "বিশ" to 20,
            "দশ" to 10,
            "পাঁচ" to 5,
            "শূন্য" to 0
        )
        for ((word, value) in wordToPct) {
            if (normalizedLower.contains(word)) return value
        }
        return null
    }

    private fun normalizeBengaliDigits(input: String): String {
        val map = mapOf(
            '০' to '0', '১' to '1', '২' to '2', '৩' to '3', '৪' to '4',
            '৫' to '5', '৬' to '6', '৭' to '7', '৮' to '8', '৯' to '9'
        )
        return buildString(input.length) {
            input.forEach { ch -> append(map[ch] ?: ch) }
        }
    }

    private fun containsAny(text: String, vararg keywords: String): Boolean {
        return keywords.any { text.contains(it) }
    }

    companion object {
        fun isScreenAnalysisRequest(prompt: String): Boolean {
            val lower = prompt.lowercase(Locale.ROOT).trim()
            val triggers = listOf(
                "analyze screen", "analyse screen", "screen analysis", "what is on my screen",
                "what's on my screen", "read screen", "read my screen", "describe screen",
                "what do you see on screen", "what is on screen",
                "স্ক্রিন এনালাইসিস", "স্ক্রিন অ্যানালাইসিস", "স্ক্রিন বিশ্লেষণ",
                "স্ক্রিনে কী আছে", "স্ক্রিনে কি আছে", "স্ক্রিনে কী দেখাচ্ছে", "স্ক্রিনে কি দেখাচ্ছে",
                "স্ক্রিন দেখো", "স্ক্রিন পড়ো", "স্ক্রিন পড়ো", "স্ক্রিনে কি", "স্ক্রিনে কী"
            )
            return triggers.any { lower.contains(it) }
        }

        fun extractNewsTopicIfRequested(prompt: String): String? {
            val lower = prompt.lowercase(Locale.ROOT).trim()
            val isNewsReq = listOf(
                "top news", "top ai news", "ai news", "latest news", "today news", "today's news",
                "headlines", "breaking news", "tech news",
                "টপ এআই নিউজ", "এআই নিউজ", "আজকের নিউজ", "আজকের খবর", "টপ নিউজ",
                "শীর্ষ খবর", "হেডলাইন", "সংবাদ বলো", "নিউজ বলো", "খবর বলো", "খবর দাও"
            ).any { lower.contains(it) }
            if (!isNewsReq) return null

            return when {
                lower.contains("ai") || lower.contains("এআই") || lower.contains("artificial intelligence") ->
                    "AI artificial intelligence news today"
                lower.contains("tech") || lower.contains("টেক") ->
                    "technology news today"
                lower.contains("bangladesh") || lower.contains("বাংলাদেশ") ->
                    "Bangladesh latest news today"
                lower.contains("cricket") || lower.contains("ক্রিকেট") ->
                    "cricket news today"
                else -> "top world technology AI news today"
            }
        }
    }
}
