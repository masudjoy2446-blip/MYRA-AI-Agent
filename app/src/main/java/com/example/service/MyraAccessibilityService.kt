package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Base64
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import com.example.data.model.ScreenSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.lang.ref.WeakReference
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.math.abs

class MyraAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val appLabelCache = ConcurrentHashMap<String, String>()
    private var lastCaptureUptimeMs = 0L
    private var pendingCaptureRunnable: Runnable? = null

    private data class ClickableCardInfo(
        val node: AccessibilityNodeInfo,
        val label: String,
        val bounds: Rect,
        val isAd: Boolean,
        val isChromeOrNav: Boolean
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        _isConnected.value = true
        captureCurrentScreen()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val eventPkg = event?.packageName?.toString().orEmpty()
        val isWindowSwitch = event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        // Skip MYRA's own Compose UI churn so orb/scroll animations never trigger accessibility tree walks
        if (eventPkg == packageName && !isWindowSwitch) return

        val now = SystemClock.uptimeMillis()
        val delayMs = when {
            isWindowSwitch && now - lastCaptureUptimeMs >= 180L -> 150L
            now - lastCaptureUptimeMs >= 750L -> 260L
            else -> 580L
        }
        pendingCaptureRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable {
            pendingCaptureRunnable = null
            lastCaptureUptimeMs = SystemClock.uptimeMillis()
            captureCurrentScreen()
        }
        pendingCaptureRunnable = r
        mainHandler.postDelayed(r, delayMs)
    }

    override fun onInterrupt() {
        _isConnected.value = false
    }

    override fun onDestroy() {
        super.onDestroy()
        pendingCaptureRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingCaptureRunnable = null
        _isConnected.value = false
        instanceRef = null
    }

    fun captureCurrentScreen() {
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString().orEmpty()
        val appLabel = resolveAppLabel(pkg)
        val texts = mutableListOf<String>()
        val clickables = mutableListOf<String>()
        traverseNode(root, texts, clickables, depth = 0)

        val rankedContent = collectClickableCards(root)
            .filter { !it.isAd && !it.isChromeOrNav && it.label.length >= 6 }
            .sortedBy { it.bounds.top }
            .map { it.label.take(90) }

        val mergedClickables = (rankedContent + clickables)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(28)

        val windowTitle = texts.firstOrNull().orEmpty().ifBlank { appLabel }
        _latestSnapshot.value = ScreenSnapshot(
            packageName = pkg,
            appLabel = appLabel,
            windowTitle = windowTitle,
            extractedText = texts.distinct().take(65).joinToString("\n"),
            clickableElements = mergedClickables,
            capturedAtMs = System.currentTimeMillis()
        )
    }

    private fun traverseNode(
        node: AccessibilityNodeInfo?,
        texts: MutableList<String>,
        clickables: MutableList<String>,
        depth: Int
    ) {
        if (node == null || depth > 14 || texts.size >= 85) return
        val label = node.text?.toString()?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }

        if (!label.isNullOrBlank()) {
            texts.add(label)
            if (node.isClickable) {
                clickables.add(label)
            }
        }
        for (i in 0 until node.childCount) {
            traverseNode(node.getChild(i), texts, clickables, depth + 1)
        }
    }

    private fun resolveAppLabel(packageName: String): String {
        if (packageName.isBlank()) return "Unknown Window"
        appLabelCache[packageName]?.let { return it }
        val resolved = try {
            val info = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            packageName
        }
        if (appLabelCache.size > 120) {
            appLabelCache.clear()
        }
        appLabelCache[packageName] = resolved
        return resolved
    }

    fun performSwipeDirection(direction: String): Boolean {
        val dir = direction.lowercase(Locale.ROOT)
        // 1. Prefer smooth touch gesture first on API 24+ so YouTube/Chrome/Reels scroll reliably without hitting horizontal chip strips
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val metrics = resources.displayMetrics
            val w = metrics.widthPixels.toFloat()
            val h = metrics.heightPixels.toFloat()
            val (startX, startY, endX, endY) = when (dir) {
                "up" -> listOf(w * 0.5f, h * 0.76f, w * 0.5f, h * 0.28f)
                "down" -> listOf(w * 0.5f, h * 0.28f, w * 0.5f, h * 0.76f)
                "left" -> listOf(w * 0.84f, h * 0.5f, w * 0.16f, h * 0.5f)
                "right" -> listOf(w * 0.16f, h * 0.5f, w * 0.84f, h * 0.5f)
                else -> listOf(w * 0.5f, h * 0.75f, w * 0.5f, h * 0.26f)
            }
            val path = Path().apply {
                moveTo(startX, startY)
                lineTo(endX, endY)
            }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, 340L))
                .build()
            if (dispatchGesture(gesture, null, null)) {
                mainHandler.postDelayed({ captureCurrentScreen() }, 440L)
                return true
            }
        }

        // 2. Fallback to native Accessibility scroll actions on vertical containers
        val root = rootInActiveWindow
        if (root != null && (dir == "up" || dir == "down")) {
            val scrollAction = if (dir == "up") {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
                } else {
                    AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                }
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id
                } else {
                    AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                }
            }
            val legacyAction = if (dir == "up") {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            } else {
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            }
            val scrollableNodes = mutableListOf<Pair<AccessibilityNodeInfo, Int>>()
            collectScrollableNodes(root, scrollAction, legacyAction, scrollableNodes, depth = 0)
            val orderedScrollables = scrollableNodes.sortedByDescending { it.second }.map { it.first }
            for (scrollable in orderedScrollables) {
                if (scrollable.performAction(scrollAction) || scrollable.performAction(legacyAction)) {
                    mainHandler.postDelayed({ captureCurrentScreen() }, 420L)
                    return true
                }
            }
        }
        return false
    }

    private fun collectScrollableNodes(
        node: AccessibilityNodeInfo?,
        actionId: Int,
        legacyActionId: Int,
        out: MutableList<Pair<AccessibilityNodeInfo, Int>>,
        depth: Int
    ) {
        if (node == null || depth > 14) return
        val supportsAction = node.isScrollable ||
            node.actionList.any { it.id == actionId || it.id == legacyActionId }
        if (supportsAction) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            val area = rect.width().coerceAtLeast(1) * rect.height().coerceAtLeast(1)
            // Focus on large vertical containers rather than narrow horizontal carousels
            if (rect.height() >= rect.width() && rect.height() > 260 && rect.width() > 200) {
                out.add(node to area)
            }
        }
        for (i in 0 until node.childCount) {
            collectScrollableNodes(node.getChild(i), actionId, legacyActionId, out, depth + 1)
        }
    }

    fun performTapAt(xRatio: Float = 0.5f, yRatio: Float = 0.5f): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val metrics = resources.displayMetrics
        val x = (metrics.widthPixels * xRatio.coerceIn(0.05f, 0.95f))
        val y = (metrics.heightPixels * yRatio.coerceIn(0.05f, 0.95f))
        return performTapAtPixels(x, y)
    }

    private fun performTapAtPixels(x: Float, y: Float): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 90L))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    suspend fun captureScreenshotBitmap(): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return withTimeoutOrNull(2200L) {
            suspendCancellableCoroutine { cont ->
                try {
                    takeScreenshot(
                        Display.DEFAULT_DISPLAY,
                        ContextCompat.getMainExecutor(this@MyraAccessibilityService),
                        object : TakeScreenshotCallback {
                            override fun onSuccess(screenshot: ScreenshotResult) {
                                val hw = screenshot.hardwareBuffer
                                val cs = screenshot.colorSpace
                                val softBitmap = try {
                                    val wrapped = Bitmap.wrapHardwareBuffer(hw, cs)
                                    val copied = wrapped?.copy(Bitmap.Config.ARGB_8888, false)
                                    wrapped?.recycle()
                                    copied
                                } catch (_: Exception) {
                                    null
                                } finally {
                                    try {
                                        hw.close()
                                    } catch (_: Exception) {
                                    }
                                }
                                if (cont.isActive) cont.resume(softBitmap)
                            }

                            override fun onFailure(errorCode: Int) {
                                if (cont.isActive) cont.resume(null)
                            }
                        }
                    )
                } catch (_: Exception) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    fun clickNodeByLabel(label: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = findNodeMatchingLabel(root, label.trim())
        if (target != null && clickSelfOrClickableParent(target)) {
            mainHandler.postDelayed({ captureCurrentScreen() }, 450L)
            return true
        }
        return clickNodeFuzzy(label)
    }

    fun clickNthContentItem(ordinal1Based: Int): Boolean {
        val root = rootInActiveWindow ?: return false
        val cards = collectClickableCards(root)
            .filter { !it.isAd && !it.isChromeOrNav && it.label.length >= 6 }
            .sortedBy { it.bounds.top }

        if (cards.isEmpty()) return false

        // Deduplicate vertically overlapping sub-cards so 1 video card = 1 item
        val distinctCards = mutableListOf<ClickableCardInfo>()
        for (card in cards) {
            val overlaps = distinctCards.any { existing ->
                abs(existing.bounds.top - card.bounds.top) < 85 &&
                    abs(existing.bounds.centerY() - card.bounds.centerY()) < 85
            }
            if (!overlaps) {
                distinctCards.add(card)
            }
        }

        val idx = (ordinal1Based - 1).coerceIn(0, distinctCards.lastIndex)
        val chosen = distinctCards[idx]
        val clicked = performClickWithTapFallback(chosen.node, chosen.bounds)
        if (clicked) {
            mainHandler.postDelayed({ captureCurrentScreen() }, 500L)
        }
        return clicked
    }

    fun clickNodeFuzzy(query: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val normalizedQuery = expandTransliterationHints(query.lowercase(Locale.ROOT))
        val stopWords = setOf(
            "youtube", "play", "song", "video", "search", "scroll", "down", "up", "click", "tap", "press", "the", "this", "on", "open",
            "গান", "গানটি", "ভিডিও", "ভিডিওটি", "ইউটিউব", "ইউটিউবে", "প্লে", "করো", "ক্লিক", "ট্যাপ", "চাপো", "স্ক্রিনে", "যে", "আছে", "ওটা", "ওটাই", "এটা", "উপরে", "নাম"
        )
        val tokens = normalizedQuery
            .replace(Regex("[^\\p{L}\\p{N}\\s.]"), " ")
            .split(Regex("\\s+"))
            .map { it.trim() }
            .filter { it.length >= 2 && it !in stopWords }

        val cards = collectClickableCards(root)
        if (cards.isEmpty()) return false

        val scored = cards.mapNotNull { card ->
            val lower = card.label.lowercase(Locale.ROOT)
            var score = 0

            if (tokens.isEmpty()) {
                if (card.isAd || card.isChromeOrNav || card.label.length < 6) return@mapNotNull null
                // Default to topmost visible content card
                score = 5000 - card.bounds.top
            } else {
                var matched = 0
                for (tok in tokens) {
                    if (lower.contains(tok)) {
                        matched += 1
                    } else if (tok.length >= 4 && fuzzySubsequenceScore(tok, lower) >= 0.72f) {
                        matched += 1
                    }
                }
                if (matched == 0) return@mapNotNull null
                score += matched * 120
                if (lower.contains(tokens.joinToString(" "))) score += 160
                if (card.label.equals(query.trim(), ignoreCase = true)) score += 300
                if (card.isAd) score -= 500
                if (card.isChromeOrNav && tokens.none { lower == it }) score -= 180
                if (lower.contains("minute") || lower.contains("second") || lower.contains("views") || lower.contains("play video")) {
                    score += 35
                }
                // Slight tie-breaker favoring higher visible cards on screen
                score -= (card.bounds.top / 60)
            }
            card to score
        }

        val best = scored.maxByOrNull { it.second }?.first ?: return false
        val clicked = performClickWithTapFallback(best.node, best.bounds)
        if (clicked) {
            mainHandler.postDelayed({ captureCurrentScreen() }, 500L)
        }
        return clicked
    }

    private fun performClickWithTapFallback(node: AccessibilityNodeInfo, bounds: Rect): Boolean {
        if (clickSelfOrClickableParent(node)) return true
        val w = resources.displayMetrics.widthPixels
        val h = resources.displayMetrics.heightPixels
        if (bounds.centerX() in 1 until w && bounds.centerY() in 1 until h) {
            return performTapAtPixels(bounds.centerX().toFloat(), bounds.centerY().toFloat())
        }
        return false
    }

    private fun clickSelfOrClickableParent(start: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = start
        while (current != null) {
            if (current.isClickable) {
                if (current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
            }
            current = current.parent
        }
        return false
    }

    private fun collectClickableCards(root: AccessibilityNodeInfo): List<ClickableCardInfo> {
        val screenH = resources.displayMetrics.heightPixels.coerceAtLeast(1000)
        val out = mutableListOf<ClickableCardInfo>()
        collectClickableCardsRecursive(root, screenH, out, depth = 0, parentHasAdSignal = false)
        return out
    }

    private fun collectClickableCardsRecursive(
        node: AccessibilityNodeInfo?,
        screenH: Int,
        out: MutableList<ClickableCardInfo>,
        depth: Int,
        parentHasAdSignal: Boolean
    ) {
        if (node == null || depth > 15 || out.size >= 55) return
        val ownText = buildString {
            node.text?.let { append(it).append(' ') }
            node.contentDescription?.let { append(it) }
        }.trim()
        val ownLower = ownText.lowercase(Locale.ROOT)
        val currentAdSignal = parentHasAdSignal ||
            ownLower.contains("sponsored") ||
            ownLower.contains("visit advertiser") ||
            ownLower.contains("why this ad") ||
            ownLower.contains("বিজ্ঞাপন")

        val isInput = node.isEditable || node.className?.toString()?.contains("EditText", ignoreCase = true) == true
        if (!isInput && node.isVisibleToUser && (node.isClickable || hasClickableAncestor(node))) {
            val label = if (node.isClickable && ownText.length < 12) {
                extractCombinedSubtreeText(node, maxDepth = 3).ifBlank { ownText }
            } else {
                ownText
            }.trim()

            if (label.length >= 2) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (rect.width() > 24 && rect.height() > 24 && rect.bottom > 0 && rect.top < screenH) {
                    val lower = label.lowercase(Locale.ROOT)
                    val isAd = isLikelyAdCard(lower, currentAdSignal)
                    val isChrome = isLikelyChromeOrNav(lower, rect, screenH)
                    out.add(ClickableCardInfo(node, label, rect, isAd, isChrome))
                }
            }
        }
        for (i in 0 until node.childCount) {
            collectClickableCardsRecursive(node.getChild(i), screenH, out, depth + 1, currentAdSignal)
        }
    }

    private fun extractCombinedSubtreeText(node: AccessibilityNodeInfo?, maxDepth: Int): String {
        if (node == null || maxDepth < 0) return ""
        val parts = mutableListOf<String>()
        fun walk(n: AccessibilityNodeInfo?, d: Int) {
            if (n == null || d > maxDepth || parts.size >= 8) return
            n.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { parts.add(it) }
            n.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { parts.add(it) }
            for (i in 0 until n.childCount) {
                walk(n.getChild(i), d + 1)
            }
        }
        walk(node, 0)
        return parts.distinct().joinToString(" • ").take(240)
    }

    private fun isLikelyAdCard(lowerLabel: String, parentHasAdSignal: Boolean): Boolean {
        if (parentHasAdSignal) return true
        val adSignals = listOf("sponsored", "visit advertiser", "why this ad", "install", "shop now", "download app", "বিজ্ঞাপন")
        return adSignals.any { lowerLabel.contains(it) }
    }

    private fun isLikelyChromeOrNav(lowerLabel: String, rect: Rect, screenH: Int): Boolean {
        if (rect.top < (screenH * 0.12f).toInt() || rect.bottom > (screenH * 0.90f).toInt()) {
            return true
        }
        if (rect.height() < 48) return true
        val navLabels = setOf(
            "home", "shorts", "subscriptions", "library", "you", "search", "voice search",
            "back", "navigate up", "more options", "action menu", "subscribe", "like",
            "dislike", "share", "save", "cast", "notifications", "create", "filter", "all",
            "videos", "channels", "playlists", "watched", "recently uploaded"
        )
        return lowerLabel in navLabels
    }

    private fun expandTransliterationHints(raw: String): String {
        val knownMap = listOf(
            "ম্যাশআপ" to "mashup",
            "ম্যাসাপ" to "mashup",
            "মেকআপ" to "mashup",
            "সানফ্লাওয়ার" to "sunflower",
            "সানফ্লাওয়ার" to "sunflower",
            "সামির" to "samir sameer",
            "বালাম" to "balam",
            "অরিজিৎ" to "arijit",
            "ইনস্টাগ্রাম" to "instagram",
            "ইন্সটাগ্রাম" to "instagram",
            "ফেসবুক" to "facebook",
            "মেসেঞ্জার" to "messenger",
            "হোয়াটসঅ্যাপ" to "whatsapp",
            "হোয়াটসঅ্যাপ" to "whatsapp",
            "সেটিংস" to "settings",
            "ইনস্টল" to "install",
            "সাবস্ক্রাইব" to "subscribe",
            "স্কিপ" to "skip",
            "সার্চ" to "search",
            "হোম" to "home"
        )
        var out = raw
        knownMap.forEach { (bn, en) ->
            if (out.contains(bn)) out = "$out $en"
        }
        val phonetic = transliterateBengaliToLatin(raw)
        if (phonetic.isNotBlank() && phonetic != raw) {
            out = "$out $phonetic"
        }
        return out
    }

    private fun fuzzySubsequenceScore(token: String, text: String): Float {
        if (token.isEmpty()) return 0f
        var ti = 0
        for (ch in text) {
            if (ch == token[ti]) {
                ti++
                if (ti == token.length) return 1.0f
            }
        }
        return ti.toFloat() / token.length.toFloat()
    }

    private fun hasClickableAncestor(start: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = start.parent
        while (current != null) {
            if (current.isClickable) return true
            current = current.parent
        }
        return false
    }

    fun setTextIntoFocusedField(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: findFirstEditableNode(root)
            ?: return false
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun findAndTypeInEditable(text: String, hints: List<String>): Boolean {
        val root = rootInActiveWindow ?: return false
        val editables = mutableListOf<AccessibilityNodeInfo>()
        collectEditableNodes(root, editables, 0)
        if (editables.isEmpty()) return false

        val matched = if (hints.isNotEmpty()) {
            editables.firstOrNull { node ->
                val hintTextCompat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    node.hintText?.toString()
                } else {
                    null
                }
                val hintStr = listOfNotNull(
                    hintTextCompat,
                    node.text?.toString(),
                    node.contentDescription?.toString(),
                    node.viewIdResourceName
                ).joinToString(" ").lowercase(Locale.ROOT)
                hints.any { h -> hintStr.contains(h.lowercase(Locale.ROOT)) }
            }
        } else null

        val target = matched ?: root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable } ?: editables.first()
        target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        var ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (!ok) {
            try {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("myra_input", text))
                ok = target.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            } catch (_: Exception) {
            }
        }
        if (ok) {
            mainHandler.postDelayed({ captureCurrentScreen() }, 300L)
        }
        return ok
    }

    private fun collectEditableNodes(
        node: AccessibilityNodeInfo?,
        out: MutableList<AccessibilityNodeInfo>,
        depth: Int
    ) {
        if (node == null || depth > 14) return
        if (node.isVisibleToUser && (node.isEditable || node.className?.toString()?.contains("EditText", ignoreCase = true) == true)) {
            out.add(node)
        }
        for (i in 0 until node.childCount) {
            collectEditableNodes(node.getChild(i), out, depth + 1)
        }
    }

    fun findAndClickByHints(hints: List<String>, topBarOnly: Boolean = false): Boolean {
        val root = rootInActiveWindow ?: return false
        val screenH = resources.displayMetrics.heightPixels.coerceAtLeast(1000)
        val candidates = mutableListOf<Pair<AccessibilityNodeInfo, Int>>()
        collectHintMatches(root, hints.map { it.lowercase(Locale.ROOT) }, topBarOnly, screenH, candidates, 0)
        val best = candidates.maxByOrNull { it.second }?.first ?: return false
        val rect = Rect().also { best.getBoundsInScreen(it) }
        val clicked = performClickWithTapFallback(best, rect)
        if (clicked) {
            mainHandler.postDelayed({ captureCurrentScreen() }, 320L)
        }
        return clicked
    }

    private fun collectHintMatches(
        node: AccessibilityNodeInfo?,
        lowerHints: List<String>,
        topBarOnly: Boolean,
        screenH: Int,
        out: MutableList<Pair<AccessibilityNodeInfo, Int>>,
        depth: Int
    ) {
        if (node == null || depth > 14) return
        if (node.isVisibleToUser) {
            val rect = Rect().also { node.getBoundsInScreen(it) }
            val inTopRange = !topBarOnly || rect.top < (screenH * 0.25f).toInt()
            if (inTopRange && rect.width() > 12 && rect.height() > 12) {
                val t = node.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
                val d = node.contentDescription?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
                val id = node.viewIdResourceName?.lowercase(Locale.ROOT).orEmpty()
                var score = 0
                for (h in lowerHints) {
                    if (t == h || d == h || id == h || id.endsWith(":id/$h")) score += 220
                    else if (d.contains(h)) score += 130
                    else if (t.contains(h)) score += 110
                    else if (id.contains(h)) score += 90
                }
                if (score > 0) {
                    if (node.isClickable) score += 60
                    if (topBarOnly && rect.top < (screenH * 0.16f).toInt()) score += 30
                    out.add(node to score)
                }
            }
        }
        for (i in 0 until node.childCount) {
            collectHintMatches(node.getChild(i), lowerHints, topBarOnly, screenH, out, depth + 1)
        }
    }

    fun hasEditableOrHintVisible(hints: List<String>): Boolean {
        val root = rootInActiveWindow ?: return false
        val editables = mutableListOf<AccessibilityNodeInfo>()
        collectEditableNodes(root, editables, 0)
        if (editables.isNotEmpty()) return true
        if (hints.isEmpty()) return false
        val screenH = resources.displayMetrics.heightPixels.coerceAtLeast(1000)
        val matches = mutableListOf<Pair<AccessibilityNodeInfo, Int>>()
        collectHintMatches(root, hints.map { it.lowercase(Locale.ROOT) }, false, screenH, matches, 0)
        return matches.isNotEmpty()
    }

    fun clickChatListResult(contactVariants: List<String>): Boolean {
        val root = rootInActiveWindow ?: return false
        val screenH = resources.displayMetrics.heightPixels.coerceAtLeast(1000)
        val tokens = contactVariants
            .flatMap { expandTransliterationHints(it.lowercase(Locale.ROOT)).split(Regex("\\s+")) }
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinct()
        if (tokens.isEmpty()) return false

        val cards = collectClickableCards(root)
        val candidates = cards.mapNotNull { card ->
            val lower = card.label.lowercase(Locale.ROOT)
            // Skip top search box & section headers / filter chips
            if (card.bounds.top < (screenH * 0.12f).toInt()) return@mapNotNull null
            if (card.bounds.height() < 65) return@mapNotNull null
            if (lower.contains("no results") || lower.contains("search")) return@mapNotNull null

            var matchedScore = 0
            for (tok in tokens) {
                if (lower.contains(tok)) {
                    matchedScore += 180
                } else if (tok.length >= 3 && fuzzySubsequenceScore(tok, lower) >= 0.78f) {
                    matchedScore += 95
                }
            }
            if (matchedScore == 0) return@mapNotNull null
            // Prefer higher rows in search results
            matchedScore -= (card.bounds.top / 40)
            card to matchedScore
        }

        val best = candidates.maxByOrNull { it.second }?.first ?: return false
        val clicked = performClickWithTapFallback(best.node, best.bounds)
        if (clicked) {
            mainHandler.postDelayed({ captureCurrentScreen() }, 350L)
        }
        return clicked
    }

    private fun findNodeMatchingLabel(node: AccessibilityNodeInfo?, label: String): AccessibilityNodeInfo? {
        if (node == null) return null
        val nodeText = node.text?.toString()?.trim().orEmpty()
        val nodeDesc = node.contentDescription?.toString()?.trim().orEmpty()
        if (nodeText.equals(label, ignoreCase = true) || nodeDesc.equals(label, ignoreCase = true)) {
            return node
        }
        for (i in 0 until node.childCount) {
            val found = findNodeMatchingLabel(node.getChild(i), label)
            if (found != null) return found
        }
        return null
    }

    private fun findFirstEditableNode(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable) return node
        for (i in 0 until node.childCount) {
            val found = findFirstEditableNode(node.getChild(i))
            if (found != null) return found
        }
        return null
    }

    companion object {
        private var instanceRef: WeakReference<MyraAccessibilityService>? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _latestSnapshot = MutableStateFlow<ScreenSnapshot?>(null)
        val latestSnapshot: StateFlow<ScreenSnapshot?> = _latestSnapshot.asStateFlow()

        fun refreshSnapshot() {
            instanceRef?.get()?.captureCurrentScreen()
        }

        fun buildScreenContextPrompt(): String {
            instanceRef?.get()?.captureCurrentScreen()
            val snap = _latestSnapshot.value ?: return ""
            if (!_isConnected.value && snap.extractedText.isBlank()) return ""
            return buildString {
                appendLine("Active Screen App: ${snap.appLabel} (${snap.packageName})")
                if (snap.windowTitle.isNotBlank()) {
                    appendLine("Window Title: ${snap.windowTitle}")
                }
                if (snap.clickableElements.isNotEmpty()) {
                    appendLine("Visible Clickable Items (top to bottom): ${snap.clickableElements.take(15).joinToString(" | ")}")
                }
                if (snap.extractedText.isNotBlank()) {
                    appendLine("Visible Screen Text:\n${snap.extractedText.take(900)}")
                }
            }.trim()
        }

        fun runGlobalAction(action: Int): Boolean {
            return instanceRef?.get()?.performGlobalAction(action) ?: false
        }

        fun scrollScreen(up: Boolean): Boolean {
            return instanceRef?.get()?.performSwipeDirection(if (up) "up" else "down") ?: false
        }

        fun swipeDirection(direction: String): Boolean {
            return instanceRef?.get()?.performSwipeDirection(direction) ?: false
        }

        fun tapCenter(): Boolean {
            return instanceRef?.get()?.performTapAt(0.5f, 0.5f) ?: false
        }

        fun tapNormalized(xRatio: Float, yRatio: Float): Boolean {
            return instanceRef?.get()?.performTapAt(xRatio, yRatio) ?: false
        }

        suspend fun captureRemoteScreenJpegBase64(
            maxWidth: Int = 420,
            quality: Int = 52
        ): String? {
            val rawBitmap = instanceRef?.get()?.captureScreenshotBitmap()
                ?: MyraScreenShareService.latestScreenBitmap.value
                ?: return null
            val ownRaw = rawBitmap !== MyraScreenShareService.latestScreenBitmap.value
            return try {
                val srcW = rawBitmap.width.coerceAtLeast(1)
                val srcH = rawBitmap.height.coerceAtLeast(1)
                val scaled = if (srcW > maxWidth) {
                    val targetH = ((srcH.toFloat() / srcW.toFloat()) * maxWidth).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(rawBitmap, maxWidth, targetH, true)
                } else {
                    rawBitmap
                }
                val baos = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(25, 85), baos)
                if (scaled !== rawBitmap) {
                    scaled.recycle()
                }
                if (ownRaw) {
                    rawBitmap.recycle()
                }
                val bytes = baos.toByteArray()
                if (bytes.isEmpty()) null else Base64.encodeToString(bytes, Base64.NO_WRAP)
            } catch (_: Exception) {
                if (ownRaw) {
                    try {
                        rawBitmap.recycle()
                    } catch (_: Exception) {
                    }
                }
                null
            }
        }

        fun clickElementByLabel(label: String): Boolean {
            return instanceRef?.get()?.clickNodeByLabel(label) ?: false
        }

        fun clickElementFuzzy(query: String): Boolean {
            return instanceRef?.get()?.clickNodeFuzzy(query) ?: false
        }

        fun clickNthContentItem(ordinal1Based: Int): Boolean {
            return instanceRef?.get()?.clickNthContentItem(ordinal1Based) ?: false
        }

        fun performTextInput(text: String): Boolean {
            return instanceRef?.get()?.setTextIntoFocusedField(text) ?: false
        }

        fun clickByHints(hints: List<String>, topBarOnly: Boolean = false): Boolean {
            return instanceRef?.get()?.findAndClickByHints(hints, topBarOnly) ?: false
        }

        fun typeIntoField(text: String, hints: List<String> = emptyList()): Boolean {
            return instanceRef?.get()?.findAndTypeInEditable(text, hints) ?: false
        }

        fun hasEditableVisible(): Boolean {
            return instanceRef?.get()?.hasEditableOrHintVisible(emptyList()) ?: false
        }

        fun clickChatResult(contactVariants: List<String>): Boolean {
            return instanceRef?.get()?.clickChatListResult(contactVariants) ?: false
        }

        fun activePackageName(): String {
            instanceRef?.get()?.captureCurrentScreen()
            return _latestSnapshot.value?.packageName.orEmpty()
        }

        fun transliterateBengaliToLatin(input: String): String {
            val map = mapOf<Char, String>(
                'অ' to "o", 'আ' to "a", 'ই' to "i", 'ঈ' to "ee", 'উ' to "u", 'ঊ' to "u",
                'এ' to "e", 'ঐ' to "oi", 'ও' to "o", 'ঔ' to "ou",
                'া' to "a", 'ি' to "i", 'ী' to "i", 'ু' to "u", 'ূ' to "u", 'ৃ' to "ri",
                'ে' to "e", 'ৈ' to "oi", 'ো' to "o", 'ৌ' to "ou",
                'ক' to "k", 'খ' to "kh", 'গ' to "g", 'ঘ' to "gh", 'ঙ' to "ng",
                'চ' to "ch", 'ছ' to "ch", 'জ' to "j", 'ঝ' to "jh", 'ঞ' to "n",
                'ট' to "t", 'ঠ' to "th", 'ড' to "d", 'ঢ' to "dh", 'ণ' to "n",
                'ত' to "t", 'থ' to "th", 'দ' to "d", 'ধ' to "dh", 'ন' to "n",
                'প' to "p", 'ফ' to "f", 'ব' to "b", 'ভ' to "bh", 'ম' to "m",
                'য' to "j", 'র' to "r", 'ল' to "l", 'শ' to "s", 'ষ' to "s", 'স' to "s",
                'হ' to "h", '\u09DC' to "r", '\u09DD' to "rh", '\u09DF' to "y",
                '\u09BC' to "", 'ং' to "ng", 'ঃ' to "h", 'ঁ' to "", '্' to ""
            )
            val vowels = setOf('অ', 'আ', 'ই', 'ঈ', 'উ', 'ঊ', 'এ', 'ঐ', 'ও', 'ঔ', 'া', 'ি', 'ী', 'ু', 'ূ', 'ৃ', 'ে', 'ৈ', 'ো', 'ৌ', '্', '\u09BC')
            val sb = StringBuilder()
            val normalized = input.replace("ড়", "\u09DC").replace("ঢ়", "\u09DD").replace("য়", "\u09DF")
            val chars = normalized.toCharArray()
            for (i in chars.indices) {
                val c = chars[i]
                val mapped = map[c]
                if (mapped != null) {
                    sb.append(mapped)
                    // Insert inherent 'a' after consonant if followed by another non-virama consonant
                    if (c !in vowels && i + 1 < chars.size) {
                        val next = chars[i + 1]
                        if (next in map && next !in vowels && next != '্' && !next.isWhitespace()) {
                            sb.append('a')
                        }
                    }
                } else {
                    sb.append(c)
                }
            }
            return sb.toString().replace(Regex("\\s+"), " ").trim()
        }

        fun showKeyboardPicker(context: Context) {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showInputMethodPicker()
        }

        fun openAccessibilitySettings(context: Context) {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}
