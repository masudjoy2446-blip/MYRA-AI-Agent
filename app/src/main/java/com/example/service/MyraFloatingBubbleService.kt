package com.example.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.example.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

class MyraFloatingBubbleService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var windowManager: WindowManager? = null
    private var rootLayout: LinearLayout? = null
    private var expandedMenu: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var isExpanded = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        createFloatingView()
        _isRunning.value = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        _isRunning.value = false
        try {
            rootLayout?.let { windowManager?.removeView(it) }
        } catch (_: Exception) {
        }
        rootLayout = null
        expandedMenu = null
        scope.cancel()
        super.onDestroy()
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    private fun createFloatingView() {
        val wm = windowManager ?: return
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(180)
        }
        layoutParams = params

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        // Main draggable orb button
        val orb = TextView(this).apply {
            text = "MYRA"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            gravity = Gravity.CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF7C5CFF.toInt(), 0xFF00C2B8.toInt())
            ).apply {
                shape = GradientDrawable.OVAL
                setStroke(dp(2), 0xCCFFFFFF.toInt())
            }
        }
        val orbSize = dp(56)
        container.addView(orb, LinearLayout.LayoutParams(orbSize, orbSize))

        // Expandable quick actions bar
        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = GradientDrawable().apply {
                setColor(0xEE141428.toInt())
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), 0x807C5CFF.toInt())
            }
        }
        val menuLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            marginStart = dp(8)
        }
        menu.addView(buildChip("কথা বলুন", 0xFF7C5CFF.toInt()) {
            collapseMenu()
            openVoiceCall()
        })
        menu.addView(buildChip("থামো", 0xFF8B2E6B.toInt()) {
            collapseMenu()
            val ve = VoiceEngine.getInstance(applicationContext)
            if (ve.isSpeakingNow()) {
                ve.interruptSpeakingForUser(notifyListener = true)
            } else {
                ve.toggleMute()
            }
        })
        menu.addView(buildChip("স্ক্রিন", 0xFF233252.toInt()) {
            collapseMenu()
            readActiveScreen()
        })
        menu.addView(buildChip("Sleep", 0xFF233252.toInt()) {
            collapseMenu()
            scope.launch {
                val summary = MyraSceneEngine.getInstance(applicationContext).runScene("sleep_mode")
                speakQuick(summary)
            }
        })
        menu.addView(buildChip("✕", 0xFF6B242B.toInt()) {
            stopSelf()
        })

        container.addView(menu, menuLp)
        expandedMenu = menu
        rootLayout = container

        // Touch handler for drag + tap-to-toggle menu
        orb.setOnTouchListener(object : View.OnTouchListener {
            private var startX = 0
            private var startY = 0
            private var touchX = 0f
            private var touchY = 0f
            private var moved = false

            override fun onTouch(v: View?, event: MotionEvent): Boolean {
                val p = layoutParams ?: return false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = p.x
                        startY = p.y
                        touchX = event.rawX
                        touchY = event.rawY
                        moved = false
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - touchX).toInt()
                        val dy = (event.rawY - touchY).toInt()
                        if (abs(dx) > 10 || abs(dy) > 10) moved = true
                        p.x = startX + dx
                        p.y = startY + dy
                        try {
                            wm.updateViewLayout(container, p)
                        } catch (_: Exception) {
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) {
                            toggleMenu()
                        }
                        return true
                    }
                }
                return false
            }
        })

        try {
            wm.addView(container, params)
        } catch (_: Exception) {
            stopSelf()
        }
    }

    private fun buildChip(label: String, bgColor: Int, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            minHeight = dp(40)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dp(18).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(6)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun toggleMenu() {
        isExpanded = !isExpanded
        expandedMenu?.visibility = if (isExpanded) View.VISIBLE else View.GONE
    }

    private fun collapseMenu() {
        isExpanded = false
        expandedMenu?.visibility = View.GONE
    }

    private fun openVoiceCall() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EXTRA_OPEN_VOICE, true)
        }
        startActivity(intent)
    }

    private fun readActiveScreen() {
        MyraAccessibilityService.refreshSnapshot()
        val snap = MyraAccessibilityService.latestSnapshot.value
        val screenText = snap?.extractedText.orEmpty()
        if (screenText.isBlank()) {
            speakQuick("স্ক্রিন পড়ার জন্য Settings থেকে MYRA Screen Reader চালু করুন।")
        } else {
            val snippet = screenText.lineSequence()
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .take(4)
                .joinToString("। ")
            speakQuick(snippet)
        }
    }

    private fun speakQuick(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        VoiceEngine.getInstance(applicationContext).speakBackgroundNotice(clean)
    }

    companion object {
        const val ACTION_STOP = "com.example.action.STOP_BUBBLE"
        const val EXTRA_OPEN_VOICE = "extra_open_voice"
        const val EXTRA_CONTROL_TAB = "extra_control_tab"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context): Pair<Boolean, String> {
            if (!Settings.canDrawOverlays(context)) {
                return false to "Allow 'Display over other apps' in Settings -> Permissions first."
            }
            return try {
                context.startService(Intent(context, MyraFloatingBubbleService::class.java))
                true to "Floating Voice Bubble started!"
            } catch (e: Exception) {
                false to "Could not start Floating Bubble: ${e.localizedMessage ?: "Error"}"
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, MyraFloatingBubbleService::class.java))
            } catch (_: Exception) {
            }
        }
    }
}
