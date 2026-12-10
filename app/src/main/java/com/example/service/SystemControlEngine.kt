package com.example.service

import android.app.Activity
import android.app.ActivityManager
import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.provider.ContactsContract
import android.provider.Settings
import android.view.KeyEvent
import com.example.data.model.ContactEntry
import com.example.data.model.InstalledAppInfo
import com.example.data.model.SystemTelemetry
import com.example.data.model.WorkspaceFile
import kotlinx.coroutines.delay
import java.io.File
import java.net.URLEncoder
import java.util.Locale

class SystemControlEngine(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    private val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val workspaceRoot: File by lazy {
        File(context.filesDir, "myra_workspace").apply {
            if (!exists()) mkdirs()
            val welcome = File(this, "welcome_myra.md")
            if (!welcome.exists()) {
                welcome.writeText(
                    "# MYRA Workspace\n\nStore notes, scripts, exported sites, and research drafts here.\n" +
                        "Use the File Manager or AI File Analysis tools to inspect or organize your files.\n"
                )
            }
        }
    }

    fun readBatteryPercent(): Int {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        return if (level >= 0 && scale > 0) (level * 100) / scale else 0
    }

    fun readTelemetry(currentBrightness: Float): SystemTelemetry {
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)
        val totalRamMb = memInfo.totalMem / (1024L * 1024L)
        val availRamMb = memInfo.availMem / (1024L * 1024L)
        val usedRamMb = (totalRamMb - availRamMb).coerceAtLeast(0L)

        val stat = StatFs(Environment.getDataDirectory().path)
        val totalBytes = stat.blockCountLong * stat.blockSizeLong
        val availBytes = stat.availableBlocksLong * stat.blockSizeLong
        val totalGb = totalBytes / (1024.0 * 1024.0 * 1024.0)
        val freeGb = availBytes / (1024.0 * 1024.0 * 1024.0)

        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0

        val network = connectivityManager.activeNetwork
        val caps = connectivityManager.getNetworkCapabilities(network)
        val netLabel = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi Connected"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular Data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Online"
        }

        return SystemTelemetry(
            ramUsedMb = usedRamMb,
            ramTotalMb = totalRamMb,
            storageFreeGb = freeGb,
            storageTotalGb = totalGb,
            batteryPercent = batteryPct,
            isCharging = isCharging,
            batteryTempC = tempTenths / 10f,
            cpuCores = Runtime.getRuntime().availableProcessors(),
            networkLabel = netLabel,
            mediaVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC),
            mediaMaxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1),
            ringVolume = audioManager.getStreamVolume(AudioManager.STREAM_RING),
            ringMaxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_RING).coerceAtLeast(1),
            alarmVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM),
            alarmMaxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM).coerceAtLeast(1),
            appBrightness = currentBrightness
        )
    }

    fun setStreamVolume(streamType: Int, value: Int) {
        val max = audioManager.getStreamMaxVolume(streamType)
        val clamped = value.coerceIn(0, max)
        audioManager.setStreamVolume(streamType, clamped, 0)
    }

    fun setMediaVolumePercent(percent: Int) {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val target = ((percent.coerceIn(0, 100) / 100f) * max).toInt()
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
    }

    fun applyWindowBrightness(activity: Activity?, level: Float) {
        val clamped = level.coerceIn(0.05f, 1.0f)
        activity?.window?.let { window ->
            val lp = window.attributes
            lp.screenBrightness = clamped
            window.attributes = lp
        }
        if (Settings.System.canWrite(context)) {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                (clamped * 255).toInt().coerceIn(10, 255)
            )
        }
    }

    fun readClipboard(): String {
        val clip = clipboardManager.primaryClip
        return if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
        } else {
            ""
        }
    }

    fun writeClipboard(label: String, text: String) {
        clipboardManager.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun clearClipboard() {
        clipboardManager.setPrimaryClip(ClipData.newPlainText("", ""))
    }

    @Volatile
    private var cachedLaunchableApps: List<InstalledAppInfo> = emptyList()
    @Volatile
    private var cachedAppsTimestampMs: Long = 0L

    fun listLaunchableApps(forceRefresh: Boolean = false): List<InstalledAppInfo> {
        val now = System.currentTimeMillis()
        if (!forceRefresh && cachedLaunchableApps.isNotEmpty() && now - cachedAppsTimestampMs < 20_000L) {
            return cachedLaunchableApps
        }
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = context.packageManager.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
        val fresh = resolveInfos
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == context.packageName) return@mapNotNull null
                val label = info.loadLabel(context.packageManager).toString()
                InstalledAppInfo(label = label, packageName = pkg)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase(Locale.ROOT) }
        cachedLaunchableApps = fresh
        cachedAppsTimestampMs = now
        return fresh
    }

    fun launchAppByNameOrPackage(query: String): Boolean {
        val raw = query.trim()
        val lower = raw.lowercase(Locale.ROOT)
        if (lower.contains("myra") || lower.contains("মায়রা") || lower.contains("মায়রা") ||
            lower.contains("মাইরা") || lower.contains("মেরা") ||
            lower.contains("lia") || lower.contains("লিয়া") || lower.contains("লিয়া")
        ) {
            val selfIntent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return false
            selfIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            context.startActivity(selfIntent)
            return true
        }

        val normalizedQuery = when {
            lower.contains("ইউটিউব") || lower.contains("youtube") -> "youtube"
            lower.contains("হোয়াটসঅ্যাপ") || lower.contains("হোয়াটসঅ্যাপ") || lower.contains("ওয়াটসঅ্যাপ") || lower.contains("ওয়াটসঅ্যাপ") || lower.contains("whatsapp") -> "whatsapp"
            lower.contains("ইনস্টাগ্রাম") || lower.contains("ইন্সটাগ্রাম") || lower.contains("ইনস্টা") || lower.contains("ইন্সটা") || lower.contains("instagram") || lower == "insta" -> "instagram"
            lower.contains("ফেসবুক") || lower.contains("facebook") || lower == "fb" -> "facebook"
            lower.contains("মেসেঞ্জার") || lower.contains("messenger") -> "messenger"
            lower.contains("টেলিগ্রাম") || lower.contains("telegram") -> "telegram"
            lower.contains("টিকটক") || lower.contains("tiktok") -> "tiktok"
            lower.contains("সেটিংস") || lower.contains("সেটিং") || lower.contains("settings") || lower == "setting" -> "settings"
            lower.contains("ক্রোম") || lower.contains("chrome") -> "chrome"
            lower.contains("জিমেইল") || lower.contains("gmail") -> "gmail"
            lower.contains("ম্যাপস") || lower.contains("ম্যাপ") || lower.contains("maps") -> "maps"
            lower.contains("প্লে স্টোর") || lower.contains("প্লে-স্টোর") || lower.contains("play store") -> "play store"
            lower.contains("স্পটিফাই") || lower.contains("spotify") -> "spotify"
            lower.contains("গ্যালারি") || lower.contains("ফটো") || lower.contains("gallery") || lower.contains("photos") -> "gallery"
            lower.contains("ক্যামেরা") || lower.contains("camera") -> "camera"
            lower.contains("ক্যালকুলেটর") || lower.contains("calculator") -> "calculator"
            lower.contains("ক্যালেন্ডার") || lower.contains("calendar") -> "calendar"
            lower.contains("ক্লক") || lower.contains("ঘড়ি") || lower.contains("ঘড়ি") || lower.contains("clock") -> "clock"
            lower.contains("ফাইল") || lower.contains("files") -> "files"
            lower.contains("কন্টাক্ট") || lower.contains("contacts") -> "contacts"
            lower.contains("মেসেজ") || lower.contains("messages") || lower == "sms" -> "messages"
            lower.contains("ফোন") || lower.contains("ডায়ালার") || lower.contains("ডায়ালার") || lower == "phone" || lower == "dialer" || lower == "phone call" -> "phone"
            else -> MyraAccessibilityService.transliterateBengaliToLatin(raw).ifBlank { raw }
        }

        val packageHints = mapOf(
            "instagram" to listOf("com.instagram.android"),
            "facebook" to listOf("com.facebook.katana", "com.facebook.lite"),
            "messenger" to listOf("com.facebook.orca", "com.facebook.mlite"),
            "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
            "youtube" to listOf("com.google.android.youtube"),
            "telegram" to listOf("org.telegram.messenger", "org.thunderdog.challegram"),
            "tiktok" to listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
            "chrome" to listOf("com.android.chrome"),
            "gmail" to listOf("com.google.android.gm"),
            "maps" to listOf("com.google.android.apps.maps"),
            "play store" to listOf("com.android.vending"),
            "spotify" to listOf("com.spotify.music"),
            "settings" to listOf("com.android.settings"),
            "phone" to listOf("com.google.android.dialer", "com.android.dialer", "com.samsung.android.dialer")
        )

        packageHints[normalizedQuery]?.forEach { pkg ->
            val pkgIntent = context.packageManager.getLaunchIntentForPackage(pkg)
            if (pkgIntent != null) {
                pkgIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(pkgIntent)
                return true
            }
        }

        val apps = listLaunchableApps()
        val match = apps.firstOrNull {
            it.packageName.equals(normalizedQuery, ignoreCase = true) ||
                it.label.equals(normalizedQuery, ignoreCase = true)
        } ?: apps.firstOrNull {
            it.packageName.contains(normalizedQuery, ignoreCase = true) ||
                it.label.contains(normalizedQuery, ignoreCase = true)
        }

        if (match != null) {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(match.packageName)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)
                return true
            }
        }

        if (normalizedQuery == "settings") {
            return try {
                val intent = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        }

        if (normalizedQuery == "phone") {
            return try {
                val dialIntent = Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(dialIntent)
                true
            } catch (_: Exception) {
                false
            }
        }

        if (normalizedQuery == "camera") {
            return try {
                val camIntent = Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(camIntent)
                true
            } catch (_: Exception) {
                try {
                    val captureIntent = Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(captureIntent)
                    true
                } catch (_: Exception) {
                    false
                }
            }
        }
        return false
    }

    fun closeOrMinimizeApp(query: String): String {
        val apps = listLaunchableApps()
        val match = apps.firstOrNull {
            it.packageName.equals(query, ignoreCase = true) ||
                it.label.contains(query, ignoreCase = true)
        }
        val wentHome = MyraAccessibilityService.runGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
        if (match != null) {
            return if (wentHome) {
                "Minimized ${match.label} and returned to Home screen"
            } else {
                "Enable Accessibility Service to minimize ${match.label}"
            }
        }
        return if (wentHome) {
            "Returned to Home screen"
        } else {
            "App '$query' not found (enable Accessibility Service to close active windows)"
        }
    }

    fun openWebUrl(url: String) {
        val normalized = if (url.startsWith("http://") || url.startsWith("https://")) url else "https://$url"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun searchWeb(query: String) {
        val encoded = URLEncoder.encode(query, "UTF-8")
        openWebUrl("https://duckduckgo.com/?q=$encoded")
    }

    fun openYouTubeSearch(query: String): Boolean {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return launchAppByNameOrPackage("YouTube")
        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
        val searchUrl = "https://www.youtube.com/results?search_query=$encoded"
        // Prefer ACTION_VIEW directly into YouTube app with CLEAR_TOP so searches refresh reliably even if YouTube is already open
        try {
            val ytViewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(searchUrl)).apply {
                setPackage("com.google.android.youtube")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            if (ytViewIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(ytViewIntent)
                return true
            }
        } catch (_: Exception) {
        }
        return try {
            val ytIntent = Intent(Intent.ACTION_SEARCH).apply {
                setPackage("com.google.android.youtube")
                putExtra(SearchManager.QUERY, cleanQuery)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            if (ytIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(ytIntent)
                true
            } else {
                openWebUrl(searchUrl)
                true
            }
        } catch (_: Exception) {
            openWebUrl(searchUrl)
            true
        }
    }

    fun isMusicPlaybackActive(): Boolean {
        return try {
            audioManager.isMusicActive
        } catch (_: Exception) {
            false
        }
    }

    fun controlMediaPlayback(command: String): Boolean {
        val keyCode = when (command.lowercase(Locale.ROOT)) {
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "stop" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        return try {
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun automateYouTubeSearchScrollAndPlay(
        query: String,
        scrollDownSteps: Int = 0,
        autoPlay: Boolean = true
    ): String {
        val cleanQuery = query.trim()
        openYouTubeSearch(cleanQuery)
        if (!MyraAccessibilityService.isConnected.value) {
            return "Opened YouTube search for '$cleanQuery'. Turn on MYRA Accessibility Service in Permissions to auto-play."
        }
        // Fast polling so MYRA replies promptly as soon as YouTube results render
        var ready = false
        for (attempt in 0 until 6) {
            delay(180L)
            val pkg = MyraAccessibilityService.activePackageName()
            val snap = MyraAccessibilityService.latestSnapshot.value
            if (pkg.contains("youtube", ignoreCase = true) &&
                snap != null &&
                snap.clickableElements.size >= 2
            ) {
                ready = true
                if (attempt >= 1) break
            }
        }
        val steps = scrollDownSteps.coerceIn(0, 4)
        repeat(steps) {
            MyraAccessibilityService.swipeDirection("up")
            delay(550L)
        }
        MyraAccessibilityService.refreshSnapshot()
        if (!autoPlay) {
            return "Searched YouTube for '$cleanQuery' and scrolled down."
        }
        val clicked = (if (cleanQuery.isNotBlank()) MyraAccessibilityService.clickElementFuzzy(cleanQuery) else false) ||
            MyraAccessibilityService.clickNthContentItem(1)
        return if (clicked) {
            "Playing '$cleanQuery' on YouTube."
        } else {
            "Opened YouTube search for '$cleanQuery'${if (!ready) " (loading)" else ""} — tap the video you prefer."
        }
    }

    private fun normalizeDigitsToAscii(raw: String): String {
        val map = mapOf(
            '০' to '0', '১' to '1', '২' to '2', '৩' to '3', '৪' to '4',
            '৫' to '5', '৬' to '6', '৭' to '7', '৮' to '8', '৯' to '9'
        )
        return buildString(raw.length) {
            raw.forEach { ch -> append(map[ch] ?: ch) }
        }
    }

    private fun toInternationalWhatsAppDigits(rawPhone: String): String {
        val ascii = normalizeDigitsToAscii(rawPhone).trim()
        val hasPlus = ascii.startsWith("+")
        val digits = ascii.filter { it.isDigit() }
        if (digits.length < 6) return ""
        if (hasPlus) return digits
        // Bangladesh local format 01XXXXXXXXX (11 digits starting with 01) -> 8801XXXXXXXXX
        if (digits.length == 11 && digits.startsWith("01")) {
            return "88$digits"
        }
        return digits.trimStart('0').ifBlank { digits }
    }

    private fun openDirectWhatsAppChat(intlDigits: String, message: String): Boolean {
        if (intlDigits.isBlank()) return false
        val encodedMsg = URLEncoder.encode(message, "UTF-8")
        val uri = Uri.parse("https://api.whatsapp.com/send?phone=$intlDigits&text=$encodedMsg")
        for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            try {
                if (context.packageManager.getLaunchIntentForPackage(pkg) != null) {
                    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                        setPackage(pkg)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    context.startActivity(intent)
                    return true
                }
            } catch (_: Exception) {
            }
        }
        return try {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun automateFacebookPost(postText: String): String {
        val cleanPost = postText.trim()
        if (cleanPost.isBlank()) {
            return "পোস্ট করার জন্য কী লিখতে হবে তা বলুন।"
        }
        writeClipboard("myra_fb_post", cleanPost)
        val launched = launchAppByNameOrPackage("facebook")
        if (!launched) {
            return "ডিভাইসে Facebook অ্যাপ খুঁজে পাওয়া যায়নি।"
        }
        if (!MyraAccessibilityService.isConnected.value) {
            return "ফেসবুক খোলা হয়েছে এবং লেখা কপি করা আছে। অটো-পোস্টের জন্য Settings -> Permissions থেকে MYRA Screen Reader চালু করুন।"
        }

        // Wait until Facebook foregrounds
        for (i in 0 until 15) {
            delay(180L)
            val pkg = MyraAccessibilityService.activePackageName()
            if (pkg.contains("facebook", ignoreCase = true)) break
        }
        delay(350L)

        // Check if composer is not open yet; if on main feed, open "What's on your mind?" / "আপনার মনে কী আছে?"
        val composerInputHints = listOf(
            "what's on your mind", "আপনার মনে কী আছে", "আপনার মনে কি আছে",
            "মনে কী আছে", "write something", "say something", "লিখুন", "post"
        )
        var composerOpen = MyraAccessibilityService.hasEditableVisible() &&
            MyraAccessibilityService.latestSnapshot.value?.extractedText
                ?.lowercase(Locale.ROOT)
                ?.let { it.contains("create post") || it.contains("পোস্ট তৈরি") || it.contains("on your mind") || it.contains("মনে কী") } == true

        if (!composerOpen) {
            val feedPromptHints = listOf(
                "what's on your mind",
                "আপনার মনে কী আছে",
                "আপনার মনে কি আছে",
                "মনে কী আছে",
                "write something here",
                "make a post",
                "create post",
                "পোস্ট তৈরি করুন",
                "লাইভ",
                "ফটো"
            )
            var opened = MyraAccessibilityService.clickByHints(
                feedPromptHints.dropLast(2),
                topBarOnly = false
            )
            if (!opened) {
                // Might be inside a post/reel or scrolled down -> go back once or tap Create (+)
                MyraAccessibilityService.runGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                delay(320L)
                opened = MyraAccessibilityService.clickByHints(
                    listOf("what's on your mind", "আপনার মনে কী আছে", "মনে কী আছে", "create post", "create", "পোস্ট তৈরি"),
                    topBarOnly = false
                )
            }
            if (opened) {
                for (attempt in 0 until 10) {
                    delay(220L)
                    if (MyraAccessibilityService.hasEditableVisible()) {
                        composerOpen = true
                        break
                    }
                }
            }
        }

        // Enter text into Facebook post composer (uses ACTION_SET_TEXT + Clipboard ACTION_PASTE backup)
        var entered = false
        for (attempt in 0 until 4) {
            if (MyraAccessibilityService.typeIntoField(cleanPost, hints = composerInputHints)) {
                entered = true
                break
            }
            delay(250L)
        }
        if (!entered) {
            return "ফেসবুক খোলা হয়েছে এবং আপনার পোস্টটি কপি করা হয়েছে — পোস্ট বক্সে পেস্ট করে দিন।"
        }

        delay(380L)
        // Some Facebook layouts show "Next" before final "Post"
        MyraAccessibilityService.clickByHints(listOf("next", "পরবর্তী"), topBarOnly = true)
        delay(220L)

        var posted = false
        for (attempt in 0 until 6) {
            if (MyraAccessibilityService.clickByHints(listOf("post", "পোস্ট", "পোস্ট করুন", "share", "শেয়ার"), topBarOnly = true)) {
                posted = true
                break
            }
            delay(220L)
        }
        return if (posted) {
            "ফেসবুকে পোস্ট করে দিয়েছি: \"$cleanPost\""
        } else {
            "ফেসবুকে পোস্টটি লিখে দিয়েছি — উপরে ডানদিকে 'Post' বাটনে ট্যাপ করলেই পাবলিশ হবে।"
        }
    }

    suspend fun automateWhatsApp(
        contactQuery: String,
        messageBody: String = "",
        makeVoiceCall: Boolean = false,
        makeVideoCall: Boolean = false
    ): String {
        val rawContact = normalizeDigitsToAscii(contactQuery).trim()
        val digitsOnlyContact = rawContact.filter { it.isDigit() }
        val isExplicitPhoneNumber = digitsOnlyContact.length >= 6 &&
            rawContact.none { it in 'A'..'Z' || it in 'a'..'z' || it in '\u0980'..'\u09FF' }
        val resolvedContact = if (isExplicitPhoneNumber) null else resolveContactCandidate(rawContact)
        val resolvedDigits = when {
            isExplicitPhoneNumber -> toInternationalWhatsAppDigits(rawContact)
            resolvedContact != null -> toInternationalWhatsAppDigits(resolvedContact.phoneNumber)
            else -> ""
        }
        val searchText = resolvedContact?.name
            ?: if (isExplicitPhoneNumber) rawContact else MyraAccessibilityService.transliterateBengaliToLatin(rawContact).ifBlank { rawContact }
        val displayLabel = resolvedContact?.name ?: rawContact

        if (!MyraAccessibilityService.isConnected.value) {
            if (!makeVoiceCall && !makeVideoCall && resolvedDigits.isNotBlank()) {
                val ok = openDirectWhatsAppChat(resolvedDigits, messageBody)
                return if (ok) "Opened WhatsApp chat for $displayLabel." else "Could not open WhatsApp."
            }
            return "Enable MYRA Screen Reader in Settings -> Permissions to automate WhatsApp calls and chats."
        }

        // Direct deep-link route when phone number is known (works for BOTH saved contacts and unsaved phone numbers!)
        if (!makeVoiceCall && !makeVideoCall && resolvedDigits.isNotBlank() && messageBody.isNotBlank()) {
            val openedDirect = openDirectWhatsAppChat(resolvedDigits, messageBody)
            if (openedDirect) {
                for (i in 0 until 15) {
                    delay(200L)
                    val pkg = MyraAccessibilityService.activePackageName()
                    if (pkg.contains("whatsapp", ignoreCase = true) && MyraAccessibilityService.hasEditableVisible()) {
                        break
                    }
                }
                delay(280L)
                var sent = false
                for (attempt in 0 until 5) {
                    if (MyraAccessibilityService.clickByHints(listOf("com.whatsapp:id/send", "send", "পাঠান"), topBarOnly = false)) {
                        sent = true
                        break
                    }
                    if (attempt == 1) {
                        MyraAccessibilityService.typeIntoField(
                            messageBody,
                            hints = listOf("entry", "message", "মেসেজ", "লিখুন")
                        )
                    }
                    delay(220L)
                }
                if (sent) {
                    return "$displayLabel-কে হোয়াটসঅ্যাপে মেসেজ পাঠিয়ে দিয়েছি: \"$messageBody\""
                }
            }
        }

        val launched = launchAppByNameOrPackage("whatsapp")
        if (!launched) {
            return "WhatsApp is not installed on this device."
        }

        // Wait until WhatsApp foregrounds
        for (i in 0 until 15) {
            delay(180L)
            val pkg = MyraAccessibilityService.activePackageName()
            if (pkg.contains("whatsapp", ignoreCase = true)) break
        }
        delay(220L)

        // If target chat is already open right in front of us, act immediately without re-searching
        val snapText = MyraAccessibilityService.latestSnapshot.value?.extractedText.orEmpty().lowercase(Locale.ROOT)
        val searchLower = searchText.lowercase(Locale.ROOT)
        val alreadyInsideTargetChat = searchText.isNotBlank() &&
            MyraAccessibilityService.activePackageName().contains("whatsapp", ignoreCase = true) &&
            snapText.lines().take(3).any { it.contains(searchLower) } &&
            snapText.contains("message")

        if (!alreadyInsideTargetChat) {
            // Step 1: Tap Search icon on WhatsApp main bar
            val searchClicked = MyraAccessibilityService.clickByHints(
                listOf("menuitem_search", "search", "ask meta ai or search", "সার্চ"),
                topBarOnly = true
            )
            if (!searchClicked) {
                // Might already be inside a chat — press back once and try search again
                MyraAccessibilityService.runGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                delay(320L)
                MyraAccessibilityService.clickByHints(
                    listOf("menuitem_search", "search", "ask meta ai or search", "সার্চ"),
                    topBarOnly = true
                )
            }
            delay(300L)

            // Step 2: Type contact name into WhatsApp search box
            val typedSearch = MyraAccessibilityService.typeIntoField(
                searchText,
                hints = listOf("search", "type", "সার্চ")
            )
            if (!typedSearch) {
                return "Opened WhatsApp, but couldn't open the search box automatically."
            }

            // Step 3: Poll for contact row & click it
            val variants = listOfNotNull(resolvedContact?.name, rawContact, searchText).distinct()
            var chatOpened = false
            for (attempt in 0 until 11) {
                delay(200L)
                if (MyraAccessibilityService.clickChatResult(variants)) {
                    chatOpened = true
                    break
                }
            }
            if (!chatOpened) {
                return "Searched '$searchText' on WhatsApp, but couldn't find that chat."
            }
            delay(380L)
        }

        // Step 4: Perform Voice Call, Video Call, or Send Message inside the opened chat
        return when {
            makeVoiceCall -> {
                var called = false
                for (attempt in 0 until 5) {
                    if (MyraAccessibilityService.clickByHints(listOf("voice call", "audio call", "voice_call", "call"), topBarOnly = true)) {
                        called = true
                        break
                    }
                    delay(200L)
                }
                if (called) {
                    delay(450L)
                    // Confirm "Start voice call?" dialog if WhatsApp prompts
                    MyraAccessibilityService.clickByHints(listOf("call", "start", "কল"), topBarOnly = false)
                    "Calling $displayLabel on WhatsApp."
                } else {
                    "Opened $displayLabel's WhatsApp chat, tap the call icon to start."
                }
            }
            makeVideoCall -> {
                var called = false
                for (attempt in 0 until 5) {
                    if (MyraAccessibilityService.clickByHints(listOf("video call", "video_call"), topBarOnly = true)) {
                        called = true
                        break
                    }
                    delay(200L)
                }
                if (called) {
                    delay(450L)
                    MyraAccessibilityService.clickByHints(listOf("call", "start", "কল"), topBarOnly = false)
                    "Starting WhatsApp video call with $displayLabel."
                } else {
                    "Opened $displayLabel's WhatsApp chat."
                }
            }
            messageBody.isNotBlank() -> {
                val typedMsg = MyraAccessibilityService.typeIntoField(
                    messageBody,
                    hints = listOf("entry", "message", "মেসেজ", "লিখুন")
                )
                if (!typedMsg) {
                    return "Opened $displayLabel's chat, tap message box to type."
                }
                delay(220L)
                var sent = false
                for (attempt in 0 until 4) {
                    if (MyraAccessibilityService.clickByHints(listOf("com.whatsapp:id/send", "send", "পাঠান"), topBarOnly = false)) {
                        sent = true
                        break
                    }
                    delay(180L)
                }
                if (sent) {
                    "$displayLabel-কে হোয়াটসঅ্যাপে মেসেজ পাঠিয়ে দিয়েছি: \"$messageBody\""
                } else {
                    "Typed message for $displayLabel in WhatsApp."
                }
            }
            else -> "Opened $displayLabel's WhatsApp chat."
        }
    }

    private fun resolveContactCandidate(rawQuery: String): ContactEntry? {
        if (rawQuery.isBlank()) return null
        val hasContacts = context.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasContacts) return null
        val contacts = readDeviceContacts(limit = 500)
        if (contacts.isEmpty()) return null
        val qLower = rawQuery.lowercase(Locale.ROOT)
        val qLatin = MyraAccessibilityService.transliterateBengaliToLatin(qLower)
        val qDigits = normalizeDigitsToAscii(rawQuery).filter { it.isDigit() }
        return contacts.firstOrNull {
            it.name.equals(rawQuery, ignoreCase = true) ||
                it.name.equals(qLatin, ignoreCase = true) ||
                (qDigits.length >= 6 && normalizeDigitsToAscii(it.phoneNumber).filter { d -> d.isDigit() }.endsWith(qDigits))
        } ?: contacts.firstOrNull {
            val cLower = it.name.lowercase(Locale.ROOT)
            cLower.contains(qLower) ||
                (qLatin.length >= 2 && cLower.contains(qLatin)) ||
                (qLatin.length >= 3 && fuzzyOrderedMatch(qLatin.replace(" ", ""), cLower.replace(" ", "")))
        }
    }

    private fun fuzzyOrderedMatch(needle: String, haystack: String): Boolean {
        if (needle.isEmpty()) return false
        var ni = 0
        for (ch in haystack) {
            if (ch == needle[ni]) {
                ni++
                if (ni == needle.length) return true
            }
        }
        return false
    }

    fun sendWhatsAppMessage(phoneDigits: String, message: String): Boolean {
        return try {
            val cleanPhone = toInternationalWhatsAppDigits(phoneDigits)
            val encodedMsg = URLEncoder.encode(message, "UTF-8")
            val uri = if (cleanPhone.isNotEmpty()) {
                Uri.parse("https://api.whatsapp.com/send?phone=$cleanPhone&text=$encodedMsg")
            } else {
                Uri.parse("https://wa.me/?text=$encodedMsg")
            }
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun dialPhone(phoneNumber: String) {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phoneNumber")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun placePhoneCall(nameOrNumber: String): String {
        val trimmed = nameOrNumber.trim()
        if (trimmed.isBlank()) return "No phone number or contact specified."
        val hasContacts = context.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        val matchedContact = if (hasContacts && trimmed.any { it.isLetter() }) {
            readDeviceContacts(limit = 100).firstOrNull {
                it.name.contains(trimmed, ignoreCase = true)
            }
        } else null

        val targetNumber = matchedContact?.phoneNumber ?: trimmed.filter { it.isDigit() || it == '+' }
        if (targetNumber.isBlank()) {
            return "Could not find phone number for '$trimmed'."
        }

        val hasCallPerm = context.checkSelfPermission(android.Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED
        val action = if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, Uri.parse("tel:$targetNumber")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        val label = matchedContact?.name ?: targetNumber
        return if (hasCallPerm) "Calling $label..." else "Opened dialer for $label"
    }

    fun readDeviceContacts(limit: Int = 40): List<ContactEntry> {
        val result = mutableListOf<ContactEntry>()
        val cursor = context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            ),
            null,
            null,
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
        )
        cursor?.use {
            val idIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val nameIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (it.moveToNext() && result.size < limit) {
                val id = if (idIdx >= 0) it.getString(idIdx) ?: "" else ""
                val name = if (nameIdx >= 0) it.getString(nameIdx) ?: "" else ""
                val num = if (numIdx >= 0) it.getString(numIdx) ?: "" else ""
                if (name.isNotBlank() && num.isNotBlank()) {
                    result.add(ContactEntry(id = id, name = name, phoneNumber = num))
                }
            }
        }
        return result.distinctBy { it.name + it.phoneNumber }
    }

    // --- Workspace File Management ---
    fun listWorkspaceFiles(subFolder: String = ""): List<WorkspaceFile> {
        val dir = resolveSafeWorkspaceFile(subFolder) ?: workspaceRoot
        val children = dir.listFiles() ?: return emptyList()
        return children
            .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
            .map { file ->
                val rel = file.relativeTo(workspaceRoot).path
                WorkspaceFile(
                    name = file.name,
                    relativePath = rel,
                    isDirectory = file.isDirectory,
                    sizeBytes = if (file.isDirectory) 0L else file.length(),
                    lastModifiedMs = file.lastModified()
                )
            }
    }

    fun listWorkspaceFolders(): List<String> {
        return listOf("") + workspaceRoot.walkTopDown()
            .filter { it != workspaceRoot && it.isDirectory }
            .map { it.relativeTo(workspaceRoot).path }
            .sorted()
            .toList()
    }

    fun searchWorkspaceFiles(query: String): List<WorkspaceFile> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return listWorkspaceFiles()
        return workspaceRoot.walkTopDown()
            .filter { it != workspaceRoot && it.name.lowercase(Locale.ROOT).contains(q) }
            .map { file ->
                WorkspaceFile(
                    name = file.name,
                    relativePath = file.relativeTo(workspaceRoot).path,
                    isDirectory = file.isDirectory,
                    sizeBytes = if (file.isDirectory) 0L else file.length(),
                    lastModifiedMs = file.lastModified()
                )
            }
            .toList()
    }

    fun createWorkspaceFile(subFolder: String, name: String, content: String): Boolean {
        val parent = resolveSafeWorkspaceFile(subFolder) ?: workspaceRoot
        val safeName = name.replace("/", "_").trim()
        if (safeName.isEmpty()) return false
        val target = File(parent, safeName)
        if (!target.canonicalPath.startsWith(workspaceRoot.canonicalPath)) return false
        target.writeText(content)
        return true
    }

    fun createWorkspaceFolder(subFolder: String, folderName: String): Boolean {
        val parent = resolveSafeWorkspaceFile(subFolder) ?: workspaceRoot
        val safeName = folderName.replace("/", "_").trim()
        if (safeName.isEmpty()) return false
        val target = File(parent, safeName)
        if (!target.canonicalPath.startsWith(workspaceRoot.canonicalPath)) return false
        return target.mkdirs()
    }

    fun renameWorkspaceFile(relativePath: String, newName: String): Boolean {
        val source = resolveSafeWorkspaceFile(relativePath) ?: return false
        val safeName = newName.replace("/", "_").trim()
        if (safeName.isEmpty() || !source.exists()) return false
        val dest = File(source.parentFile ?: workspaceRoot, safeName)
        if (!dest.canonicalPath.startsWith(workspaceRoot.canonicalPath)) return false
        return source.renameTo(dest)
    }

    fun moveWorkspaceFile(relativePath: String, targetFolderRelPath: String): Boolean {
        val source = resolveSafeWorkspaceFile(relativePath) ?: return false
        val destDir = if (targetFolderRelPath.isBlank()) workspaceRoot else resolveSafeWorkspaceFile(targetFolderRelPath)
        if (destDir == null || !destDir.isDirectory || !source.exists()) return false
        val dest = File(destDir, source.name)
        if (!dest.canonicalPath.startsWith(workspaceRoot.canonicalPath)) return false
        return source.renameTo(dest)
    }

    fun deleteWorkspaceFile(relativePath: String): Boolean {
        val target = resolveSafeWorkspaceFile(relativePath) ?: return false
        if (target == workspaceRoot) return false
        return if (target.isDirectory) target.deleteRecursively() else target.delete()
    }

    fun readWorkspaceFileText(relativePath: String): String {
        val target = resolveSafeWorkspaceFile(relativePath) ?: return ""
        if (!target.exists() || target.isDirectory) return ""
        return target.readText().take(24_000)
    }

    fun setFlashlightEnabled(enabled: Boolean): Boolean {
        return try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraIds = cameraManager.cameraIdList
            val targetId = cameraIds.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
            } ?: cameraIds.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return false
            cameraManager.setTorchMode(targetId, enabled)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun resolveSafeWorkspaceFile(relativePath: String): File? {
        val target = if (relativePath.isBlank()) workspaceRoot else File(workspaceRoot, relativePath)
        return if (target.canonicalPath.startsWith(workspaceRoot.canonicalPath)) target else null
    }
}
