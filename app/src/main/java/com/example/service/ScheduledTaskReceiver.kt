package com.example.service

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.AutomationWorkflow
import java.util.Calendar

class ScheduledTaskReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val name = intent.getStringExtra(EXTRA_WORKFLOW_NAME) ?: "MYRA Scheduled Task"
        val actionType = intent.getStringExtra(EXTRA_ACTION_TYPE) ?: "ai_briefing"
        val actionParam = intent.getStringExtra(EXTRA_ACTION_PARAM).orEmpty()
        val workflowId = intent.getStringExtra(EXTRA_WORKFLOW_ID) ?: name

        TaskScheduler.ensureNotificationChannel(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_WORKFLOW_ID, workflowId)
            putExtra(EXTRA_ACTION_TYPE, actionType)
            putExtra(EXTRA_ACTION_PARAM, actionParam)
        }
        val contentPending = PendingIntent.getActivity(
            context,
            workflowId.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val detail = if (actionParam.isNotBlank()) "$actionType • $actionParam" else actionType
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle("MYRA Reminder: $name")
            .setContentText("Scheduled automation ready ($detail)")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentPending)
            .build()

        val canNotify = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (canNotify) {
            try {
                NotificationManagerCompat.from(context).notify(workflowId.hashCode(), notification)
            } catch (_: SecurityException) {
            }
        }
    }

    companion object {
        const val CHANNEL_ID = "myra_scheduled_tasks"
        const val EXTRA_WORKFLOW_ID = "workflow_id"
        const val EXTRA_WORKFLOW_NAME = "workflow_name"
        const val EXTRA_ACTION_TYPE = "action_type"
        const val EXTRA_ACTION_PARAM = "action_param"
    }
}

object TaskScheduler {
    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                ScheduledTaskReceiver.CHANNEL_ID,
                "MYRA Scheduled Tasks",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Scheduled reminders and automation triggers from MYRA."
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    fun scheduleWorkflow(context: Context, workflow: AutomationWorkflow): Boolean {
        if (!workflow.enabled || workflow.triggerType != "scheduled") return false
        val parts = workflow.scheduleTime.trim().split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: return false
        val minute = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0

        ensureNotificationChannel(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ScheduledTaskReceiver::class.java).apply {
            putExtra(ScheduledTaskReceiver.EXTRA_WORKFLOW_ID, workflow.id)
            putExtra(ScheduledTaskReceiver.EXTRA_WORKFLOW_NAME, workflow.name)
            putExtra(ScheduledTaskReceiver.EXTRA_ACTION_TYPE, workflow.actionType)
            putExtra(ScheduledTaskReceiver.EXTRA_ACTION_PARAM, workflow.actionParam)
        }
        val pending = PendingIntent.getBroadcast(
            context,
            workflow.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        alarmManager.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            cal.timeInMillis,
            AlarmManager.INTERVAL_DAY,
            pending
        )
        return true
    }

    fun cancelWorkflow(context: Context, workflowId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ScheduledTaskReceiver::class.java)
        val pending = PendingIntent.getBroadcast(
            context,
            workflowId.hashCode(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pending != null) {
            alarmManager.cancel(pending)
            pending.cancel()
        }
    }
}
