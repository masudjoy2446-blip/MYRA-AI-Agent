package com.example.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Foreground MediaProjection service enabling live Screen Sharing in MYRA's Live AI HUD.
 * Captures periodic downscaled frames of the active screen across apps so MYRA can see and
 * answer questions about whatever is visible on the user's phone.
 */
class MyraScreenShareService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private var lastFrameAtMs: Long = 0L

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            Handler(Looper.getMainLooper()).post {
                tearDownProjection()
                stopSelf()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                tearDownProjection()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }

                if (resultCode != Activity.RESULT_OK || resultData == null) {
                    _statusNote.value = "Screen share permission was cancelled."
                    stopSelf()
                    return START_NOT_STICKY
                }

                if (!promoteForeground()) {
                    stopSelf()
                    return START_NOT_STICKY
                }

                startProjection(resultCode, resultData)
            }
            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_NOT_STICKY
    }

    private fun promoteForeground(): Boolean {
        ensureChannel()
        val notification = buildNotification()
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (_: SecurityException) {
            _statusNote.value = "Screen share permission denied by Android."
            false
        }
    }

    private fun startProjection(resultCode: Int, resultData: Intent) {
        tearDownProjection()
        try {
            val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = mgr.getMediaProjection(resultCode, resultData) ?: run {
                _statusNote.value = "Unable to start screen capture session."
                stopSelf()
                return
            }
            mediaProjection = projection

            val thread = HandlerThread("MyraScreenShareThread").apply { start() }
            captureThread = thread
            val handler = Handler(thread.looper)
            captureHandler = handler

            // Register callback before creating VirtualDisplay (required on Android 14+)
            projection.registerCallback(projectionCallback, handler)

            val metrics = DisplayMetrics()
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            @Suppress("DEPRECATION")
            wm.defaultDisplay?.getRealMetrics(metrics)
            val rawW = metrics.widthPixels.coerceAtLeast(720)
            val rawH = metrics.heightPixels.coerceAtLeast(1280)
            val density = metrics.densityDpi.coerceAtLeast(160)

            val scale = minOf(1f, 540f / rawW.toFloat())
            val targetW = (rawW * scale).toInt().coerceAtLeast(360)
            val targetH = (rawH * scale).toInt().coerceAtLeast(640)

            val reader = ImageReader.newInstance(targetW, targetH, PixelFormat.RGBA_8888, 2)
            imageReader = reader
            reader.setOnImageAvailableListener({ r ->
                val img = try {
                    r.acquireLatestImage()
                } catch (_: Exception) {
                    null
                } ?: return@setOnImageAvailableListener

                try {
                    val now = System.currentTimeMillis()
                    if (now - lastFrameAtMs < 950L && _latestScreenBitmap.value != null) {
                        return@setOnImageAvailableListener
                    }
                    lastFrameAtMs = now
                    val plane = img.planes.firstOrNull() ?: return@setOnImageAvailableListener
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * targetW
                    val paddedWidth = targetW + (rowPadding / pixelStride).coerceAtLeast(0)

                    val paddedBitmap = Bitmap.createBitmap(
                        paddedWidth,
                        targetH,
                        Bitmap.Config.ARGB_8888
                    )
                    paddedBitmap.copyPixelsFromBuffer(buffer)
                    val cleanBitmap = if (paddedWidth != targetW) {
                        Bitmap.createBitmap(paddedBitmap, 0, 0, targetW, targetH).also {
                            paddedBitmap.recycle()
                        }
                    } else {
                        paddedBitmap
                    }
                    _latestScreenBitmap.value = cleanBitmap
                } catch (_: Exception) {
                } finally {
                    img.close()
                }
            }, handler)

            virtualDisplay = projection.createVirtualDisplay(
                "MYRA_ScreenShare",
                targetW,
                targetH,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                handler
            )
            _isScreenSharing.value = true
            _statusNote.value = "Screen Share active across apps."
        } catch (e: Exception) {
            _statusNote.value = "Screen Share error: ${e.localizedMessage ?: "Failed"}"
            tearDownProjection()
            stopSelf()
        }
    }

    private fun tearDownProjection() {
        _isScreenSharing.value = false
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {
        }
        virtualDisplay = null
        try {
            imageReader?.setOnImageAvailableListener(null, null)
            imageReader?.close()
        } catch (_: Exception) {
        }
        imageReader = null
        try {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        } catch (_: Exception) {
        }
        mediaProjection = null
        try {
            captureThread?.quitSafely()
        } catch (_: Exception) {
        }
        captureThread = null
        captureHandler = null
    }

    override fun onDestroy() {
        tearDownProjection()
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            201,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, MyraScreenShareService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            202,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("${getString(R.string.app_name)} Live Screen Share")
            .setContentText("Sharing screen privately with MYRA for real-time vision help")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(0, "Stop Share", stopPending)
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Live Screen Share",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Allows MYRA to see your live phone screen while sharing."
                    setShowBadge(false)
                }
                mgr.createNotificationChannel(channel)
            }
        }
    }

    companion object {
        private const val CHANNEL_ID = "myra_screen_share_channel"
        private const val NOTIFICATION_ID = 7702
        private const val ACTION_START = "com.example.action.SCREEN_SHARE_START"
        private const val ACTION_STOP = "com.example.action.SCREEN_SHARE_STOP"
        private const val EXTRA_RESULT_CODE = "extra_result_code"
        private const val EXTRA_RESULT_DATA = "extra_result_data"

        private val _isScreenSharing = MutableStateFlow(false)
        val isScreenSharing: StateFlow<Boolean> = _isScreenSharing.asStateFlow()

        private val _latestScreenBitmap = MutableStateFlow<Bitmap?>(null)
        val latestScreenBitmap: StateFlow<Bitmap?> = _latestScreenBitmap.asStateFlow()

        private val _statusNote = MutableStateFlow<String?>(null)
        val statusNote: StateFlow<String?> = _statusNote.asStateFlow()

        private val _latestCameraBitmap = MutableStateFlow<Bitmap?>(null)
        val latestCameraBitmap: StateFlow<Bitmap?> = _latestCameraBitmap.asStateFlow()

        fun updateCameraFrame(bitmap: Bitmap?) {
            _latestCameraBitmap.value = bitmap
        }

        fun clearCameraFrame() {
            _latestCameraBitmap.value = null
        }

        fun start(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, MyraScreenShareService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            _isScreenSharing.value = false
            _latestScreenBitmap.value = null
            try {
                context.stopService(Intent(context, MyraScreenShareService::class.java))
            } catch (_: Exception) {
            }
        }
    }
}
