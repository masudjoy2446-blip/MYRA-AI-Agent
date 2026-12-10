package com.example.service

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CapturedNotificationItem(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val sender: String,
    val messageText: String,
    val timestampMs: Long,
    val hasDirectReply: Boolean
)

class MyraNotificationListenerService : NotificationListenerService() {

    private var lastSpokenSignature: String = ""
    private var lastSpokenAtMs: Long = 0L

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isServiceConnected.value = true
        try {
            activeNotifications?.take(12)?.forEach { sbn ->
                ingestNotification(sbn, speakIfEnabled = false)
            }
        } catch (_: Exception) {
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _isServiceConnected.value = false
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        ingestNotification(sbn, speakIfEnabled = true)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        synchronized(replyActionMap) {
            replyActionMap.remove(sbn.key)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
    }

    private fun ingestNotification(sbn: StatusBarNotification, speakIfEnabled: Boolean) {
        val pkg = sbn.packageName ?: return
        if (pkg == packageName || pkg == "android" || pkg == "com.android.systemui") return
        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = (
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: extras.getCharSequence(Notification.EXTRA_TEXT)
                ?: extras.getCharSequence(Notification.EXTRA_SUB_TEXT)
            )?.toString()?.trim().orEmpty()

        if (title.isBlank() && text.isBlank()) return
        if (text.contains("checking for new messages", ignoreCase = true)) return

        val appLabel = resolveFriendlyAppLabel(pkg)
        val replyPair = findDirectReplyAction(notification)
        if (replyPair != null) {
            synchronized(replyActionMap) {
                if (replyActionMap.size >= 30) {
                    val firstKey = replyActionMap.keys.firstOrNull()
                    if (firstKey != null) replyActionMap.remove(firstKey)
                }
                replyActionMap[sbn.key] = replyPair
            }
        }

        val item = CapturedNotificationItem(
            key = sbn.key,
            packageName = pkg,
            appLabel = appLabel,
            sender = title.ifBlank { appLabel },
            messageText = text.ifBlank { title },
            timestampMs = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis(),
            hasDirectReply = replyPair != null
        )

        val current = _recentNotifications.value.toMutableList()
        current.removeAll { it.key == item.key }
        current.add(0, item)
        _recentNotifications.value = current.take(20)

        if (speakIfEnabled && isAutoSpeakEnabled(applicationContext)) {
            val sig = "${item.sender}|${item.messageText}"
            val now = System.currentTimeMillis()
            if (sig != lastSpokenSignature || now - lastSpokenAtMs > 6000L) {
                lastSpokenSignature = sig
                lastSpokenAtMs = now
                val hasBn = item.messageText.any { it in '\u0980'..'\u09FF' } ||
                    item.sender.any { it in '\u0980'..'\u09FF' }
                val announcement = if (hasBn) {
                    "${item.appLabel}-এ ${item.sender} মেসেজ দিয়েছে: ${item.messageText}"
                } else {
                    "New ${item.appLabel} message from ${item.sender}: ${item.messageText}"
                }
                speakText(announcement)
            }
        }
    }

    private fun findDirectReplyAction(notification: Notification): Pair<Notification.Action, RemoteInput>? {
        val actions = notification.actions ?: return null
        for (action in actions) {
            val inputs = action.remoteInputs ?: continue
            val textInput = inputs.firstOrNull { it.allowFreeFormInput } ?: inputs.firstOrNull()
            if (textInput != null && action.actionIntent != null) {
                return action to textInput
            }
        }
        return null
    }

    private fun resolveFriendlyAppLabel(pkg: String): String {
        return when (pkg) {
            "com.whatsapp", "com.whatsapp.w4b" -> "WhatsApp"
            "com.facebook.orca" -> "Messenger"
            "com.facebook.katana", "com.facebook.lite" -> "Facebook"
            "com.google.android.apps.messaging", "com.android.mms" -> "Messages"
            "org.telegram.messenger" -> "Telegram"
            "com.google.android.gm" -> "Gmail"
            "com.instagram.android" -> "Instagram"
            else -> try {
                val pm = packageManager
                val info = pm.getApplicationInfo(pkg, 0)
                pm.getApplicationLabel(info).toString()
            } catch (_: Exception) {
                pkg.substringAfterLast('.')
            }
        }
    }

    private fun speakText(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        VoiceEngine.getInstance(applicationContext).speakBackgroundNotice(clean)
    }

    companion object {
        private const val PREFS_NAME = "myra_notif_reader_prefs"
        private const val KEY_AUTO_SPEAK = "auto_speak_notifications"

        private val _isServiceConnected = MutableStateFlow(false)
        val isServiceConnected: StateFlow<Boolean> = _isServiceConnected.asStateFlow()

        private val _recentNotifications = MutableStateFlow<List<CapturedNotificationItem>>(emptyList())
        val recentNotifications: StateFlow<List<CapturedNotificationItem>> = _recentNotifications.asStateFlow()

        private val _autoSpeakEnabled = MutableStateFlow(false)
        val autoSpeakEnabled: StateFlow<Boolean> = _autoSpeakEnabled.asStateFlow()

        private val replyActionMap = LinkedHashMap<String, Pair<Notification.Action, RemoteInput>>()

        fun isPermissionEnabled(context: Context): Boolean {
            return NotificationManagerCompat.getEnabledListenerPackages(context)
                .contains(context.packageName)
        }

        fun isAutoSpeakEnabled(context: Context): Boolean {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val enabled = prefs.getBoolean(KEY_AUTO_SPEAK, false)
            if (_autoSpeakEnabled.value != enabled) {
                _autoSpeakEnabled.value = enabled
            }
            return enabled
        }

        fun setAutoSpeakEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_AUTO_SPEAK, enabled)
                .apply()
            _autoSpeakEnabled.value = enabled
        }

        fun replyToNotification(
            context: Context,
            notificationKey: String?,
            replyText: String
        ): Pair<Boolean, String> {
            val cleanReply = replyText.trim()
            if (cleanReply.isBlank()) return false to "Enter a reply message first."
            val targetKey = notificationKey ?: _recentNotifications.value.firstOrNull { it.hasDirectReply }?.key
                ?: return false to "No replyable notification found right now."

            val pair = synchronized(replyActionMap) { replyActionMap[targetKey] }
                ?: return false to "This notification does not support quick inline reply."

            return try {
                val (action, remoteInput) = pair
                val intent = Intent()
                val results = Bundle().apply {
                    putCharSequence(remoteInput.resultKey, cleanReply)
                }
                RemoteInput.addResultsToIntent(arrayOf(remoteInput), intent, results)
                action.actionIntent.send(context, 0, intent)
                val sender = _recentNotifications.value.firstOrNull { it.key == targetKey }?.sender ?: "contact"
                true to "Sent reply '$cleanReply' to $sender!"
            } catch (e: Exception) {
                false to "Could not send notification reply: ${e.localizedMessage ?: "Expired"}"
            }
        }

        fun buildSummaryForSpeech(isBengali: Boolean): String {
            val items = _recentNotifications.value.take(3)
            if (items.isEmpty()) {
                return if (isBengali) {
                    "এখন নতুন কোনো সেভ করা মেসেজ বা নোটিফিকেশন নেই।"
                } else {
                    "There are no recent captured notifications right now."
                }
            }
            return if (isBengali) {
                items.joinToString(" ") {
                    "${it.appLabel}-এ ${it.sender}: ${it.messageText}।"
                }
            } else {
                items.joinToString(" ") {
                    "On ${it.appLabel}, ${it.sender} said: ${it.messageText}."
                }
            }
        }
    }
}
