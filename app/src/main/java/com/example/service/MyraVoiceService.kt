package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

class MyraVoiceService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                onStopRequested?.invoke()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_MUTE -> {
                onToggleMuteRequested?.invoke()
                val nextMuted = intent.getBooleanExtra(EXTRA_IS_MUTED, false)
                val hasMicPerm = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (hasMicPerm) {
                    val label = if (nextMuted) "মাইক্রোফোন মিউট করা আছে" else DEFAULT_STATUS
                    promoteForeground(label, nextMuted)
                }
            }
            ACTION_INTERRUPT -> {
                onInterruptRequested?.invoke()
                val hasMicPerm = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (hasMicPerm) {
                    promoteForeground(DEFAULT_STATUS, isMuted = false)
                }
            }
            ACTION_UPDATE_STATUS -> {
                val statusLabel = intent.getStringExtra(EXTRA_STATUS_TEXT) ?: DEFAULT_STATUS
                val isMuted = intent.getBooleanExtra(EXTRA_IS_MUTED, false)
                val hasMicPerm = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (hasMicPerm) {
                    promoteForeground(statusLabel, isMuted)
                }
            }
            else -> {
                val hasMicPerm = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (!hasMicPerm) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val statusLabel = intent?.getStringExtra(EXTRA_STATUS_TEXT) ?: DEFAULT_STATUS
                val isMuted = intent?.getBooleanExtra(EXTRA_IS_MUTED, false) ?: false
                promoteForeground(statusLabel, isMuted)
            }
        }
        return START_STICKY
    }

    private fun promoteForeground(statusText: String, isMuted: Boolean = false) {
        ensureNotificationChannel()
        val notification = buildNotification(statusText, isMuted)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: SecurityException) {
            stopSelf()
        }
    }

    private fun buildNotification(statusText: String, isMuted: Boolean): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MyraFloatingBubbleService.EXTRA_OPEN_VOICE, true)
        }
        val openPending = PendingIntent.getActivity(
            this,
            101,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val muteIntent = Intent(this, MyraVoiceService::class.java).apply {
            action = ACTION_TOGGLE_MUTE
            putExtra(EXTRA_IS_MUTED, !isMuted)
        }
        val mutePending = PendingIntent.getService(
            this,
            103,
            muteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val interruptIntent = Intent(this, MyraVoiceService::class.java).apply {
            action = ACTION_INTERRUPT
        }
        val interruptPending = PendingIntent.getService(
            this,
            104,
            interruptIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, MyraVoiceService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            102,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("${getString(R.string.app_name)} ভয়েস সার্ভিস")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(0, if (isMuted) "আনমিউট" else "মিউট", mutePending)
            .addAction(0, "থামো / শুনুন", interruptPending)
            .addAction(0, "বন্ধ করুন", stopPending)
            .build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Hands-Free Voice Companion",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Keeps MYRA voice listening active across apps."
                    setShowBadge(false)
                }
                mgr.createNotificationChannel(channel)
            }
        }
    }

    companion object {
        private const val CHANNEL_ID = "myra_voice_channel"
        private const val NOTIFICATION_ID = 7701
        private const val ACTION_START = "com.example.action.VOICE_START"
        private const val ACTION_UPDATE_STATUS = "com.example.action.VOICE_STATUS"
        private const val ACTION_TOGGLE_MUTE = "com.example.action.VOICE_TOGGLE_MUTE"
        private const val ACTION_INTERRUPT = "com.example.action.VOICE_INTERRUPT"
        private const val ACTION_STOP = "com.example.action.VOICE_STOP"
        private const val EXTRA_STATUS_TEXT = "extra_status_text"
        private const val EXTRA_IS_MUTED = "extra_is_muted"
        private const val DEFAULT_STATUS = "অন্য অ্যাপেও আমি শুনছি..."

        @Volatile
        var onStopRequested: (() -> Unit)? = null

        @Volatile
        var onToggleMuteRequested: (() -> Unit)? = null

        @Volatile
        var onInterruptRequested: (() -> Unit)? = null

        fun startOrUpdate(
            context: Context,
            statusText: String = DEFAULT_STATUS,
            isMuted: Boolean = false
        ) {
            val hasMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasMic) return
            val intent = Intent(context, MyraVoiceService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_STATUS_TEXT, statusText)
                putExtra(EXTRA_IS_MUTED, isMuted)
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, MyraVoiceService::class.java))
            } catch (_: Exception) {
            }
        }
    }
}
