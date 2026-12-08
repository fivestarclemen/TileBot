package com.kelley.tilebot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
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
import android.view.WindowManager

/** Foreground service that holds the screen capture and runs the bot loop. */
class CaptureService : Service() {
    companion object {
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        const val ACTION_STOP = "stop"
        private const val CH = "tilebot"
        private const val CH_ALERT = "tilebot_alert"
    }

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var imgThread: HandlerThread? = null
    private var botThread: Thread? = null

    private val lock = Object()
    private var latest: IntArray? = null
    private var width = 0
    private var height = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        createChannels()
        val notif = buildNotification("TileBot is running – use the ▶/⏸ panel in the game")
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(1, notif)

        val code = intent?.getIntExtra(EXTRA_CODE, 0) ?: 0
        @Suppress("DEPRECATION")
        val data: Intent? = intent?.getParcelableExtra(EXTRA_DATA)
        if (data == null) { stopSelf(); return START_NOT_STICKY }

        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = mpm.getMediaProjection(code, data)
        startCapture()
        startBot()
        return START_NOT_STICKY
    }

    private fun startCapture() {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds; width = b.width(); height = b.height()
        } else {
            val m = android.util.DisplayMetrics()
            @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m); width = m.widthPixels; height = m.heightPixels
        }
        val dpi = resources.displayMetrics.densityDpi
        imgThread = HandlerThread("capture").also { it.start() }
        val handler = Handler(imgThread!!.looper)

        projection!!.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { Bot.running = false; Bot.setStatus("Screen capture stopped"); stopSelf() }
        }, handler)

        reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2).apply {
            setOnImageAvailableListener({ r ->
                val img = r.acquireLatestImage() ?: return@setOnImageAvailableListener
                try {
                    val plane = img.planes[0]
                    val padW = plane.rowStride / plane.pixelStride
                    val bmp = Bitmap.createBitmap(padW, height, Bitmap.Config.ARGB_8888)
                    bmp.copyPixelsFromBuffer(plane.buffer)
                    val px = IntArray(width * height)
                    bmp.getPixels(px, 0, width, 0, 0, width, height)
                    bmp.recycle()
                    synchronized(lock) { latest = px }
                } finally { img.close() }
            }, handler)
        }
        display = projection!!.createVirtualDisplay(
            "TileBot", width, height, dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader!!.surface, null, handler
        )
    }

    private fun startBot() {
        Bot.loadSettings(this)
        Bot.running = true
        Bot.paused = false
        Bot.setStatus("Running…")
        botThread = Thread {
            Bot.loop(
                grab = { synchronized(lock) { latest?.let { Triple(it, width, height) } } },
                notifyStuck = { reason -> alert("TileBot paused", "$reason – use a booster, then press ▶") }
            )
        }.also { it.start() }
    }

    override fun onDestroy() {
        Bot.running = false
        Bot.setStatus("Stopped")
        botThread?.interrupt()
        display?.release(); reader?.close(); projection?.stop(); imgThread?.quitSafely()
        super.onDestroy()
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "TileBot running", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_ALERT, "TileBot alerts", NotificationManager.IMPORTANCE_HIGH)
            .apply { enableVibration(true) })
    }

    private fun buildNotification(text: String): Notification {
        val stop = PendingIntent.getService(this, 0,
            Intent(this, CaptureService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CH)
            .setContentTitle("TileBot").setContentText(text)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .setOngoing(true).build()
    }

    private fun alert(title: String, text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(2, Notification.Builder(this, CH_ALERT)
            .setContentTitle(title).setContentText(text)
            .setSmallIcon(android.R.drawable.ic_dialog_alert).setAutoCancel(true).build())
    }
}
