package com.example.service

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MyraHomeWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId, context.getString(R.string.widget_status_ready))
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_RUN_SCENE) {
            val sceneId = intent.getStringExtra(EXTRA_SCENE_ID) ?: return
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val resultText = MyraSceneEngine.getInstance(context.applicationContext).runScene(sceneId)
                    val mgr = AppWidgetManager.getInstance(context)
                    val ids = mgr.getAppWidgetIds(ComponentName(context, MyraHomeWidgetProvider::class.java))
                    val shortStatus = if (sceneId == "sleep_mode") "Sleep ON" else "Movie ON"
                    ids.forEach { id ->
                        updateWidget(context, mgr, id, shortStatus)
                    }
                    if (resultText.isBlank()) {
                        // noop
                    }
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        const val ACTION_RUN_SCENE = "com.example.action.WIDGET_RUN_SCENE"
        const val EXTRA_SCENE_ID = "extra_scene_id"

        fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            statusLabel: String
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_myra_quick)
            views.setTextViewText(R.id.widget_status, statusLabel)

            // 1. Voice Call button
            val voiceIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MyraFloatingBubbleService.EXTRA_OPEN_VOICE, true)
            }
            views.setOnClickPendingIntent(
                R.id.widget_btn_voice,
                PendingIntent.getActivity(
                    context,
                    201,
                    voiceIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )

            // 2. IR Remote button
            val irIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MyraFloatingBubbleService.EXTRA_CONTROL_TAB, 1)
            }
            views.setOnClickPendingIntent(
                R.id.widget_btn_ir,
                PendingIntent.getActivity(
                    context,
                    202,
                    irIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )

            // 3. Sleep Scene broadcast
            val sleepIntent = Intent(context, MyraHomeWidgetProvider::class.java).apply {
                action = ACTION_RUN_SCENE
                putExtra(EXTRA_SCENE_ID, "sleep_mode")
            }
            views.setOnClickPendingIntent(
                R.id.widget_btn_sleep,
                PendingIntent.getBroadcast(
                    context,
                    203,
                    sleepIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )

            // 4. Movie Scene broadcast
            val movieIntent = Intent(context, MyraHomeWidgetProvider::class.java).apply {
                action = ACTION_RUN_SCENE
                putExtra(EXTRA_SCENE_ID, "movie_mode")
            }
            views.setOnClickPendingIntent(
                R.id.widget_btn_movie,
                PendingIntent.getBroadcast(
                    context,
                    204,
                    movieIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        fun requestPinWidget(context: Context): Pair<Boolean, String> {
            val mgr = AppWidgetManager.getInstance(context)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && mgr.isRequestPinAppWidgetSupported) {
                val provider = ComponentName(context, MyraHomeWidgetProvider::class.java)
                val accepted = mgr.requestPinAppWidget(provider, null, null)
                return if (accepted) {
                    true to "Confirm 'Add to Home screen' to place the MYRA Quick Widget!"
                } else {
                    false to "Your launcher declined automatic pinning. Long-press your Home screen -> Widgets -> MYRA."
                }
            }
            return false to "Long-press your Home screen -> Widgets -> select 'MYRA Quick Voice & Scenes'."
        }
    }
}
