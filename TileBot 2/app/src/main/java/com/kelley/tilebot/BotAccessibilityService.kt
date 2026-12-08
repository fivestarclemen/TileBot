package com.kelley.tilebot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Performs the taps (via dispatchGesture), tracks which app is in front, and shows a small
 * floating ▶/⏸ panel over the game so you can pause/resume without leaving it.
 */
class BotAccessibilityService : AccessibilityService() {
    companion object { @Volatile var instance: BotAccessibilityService? = null }

    @Volatile var foregroundPackage: String = ""
    private val main = Handler(Looper.getMainLooper())
    private var panel: LinearLayout? = null
    private var statusView: TextView? = null
    private var toggle: Button? = null

    override fun onServiceConnected() {
        instance = this
        Bot.loadSettings(this)
        showPanel()
        Bot.onStatus = { s -> main.post { statusView?.text = s; refreshToggle() } }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString() ?: return
            val cls = event.className?.toString() ?: ""
            // Ignore our own floating panel and the system UI; but do notice when the TileBot screen opens.
            if (pkg == packageName) { if (cls == MainActivity::class.java.name) foregroundPackage = pkg }
            else if (pkg != "com.android.systemui") foregroundPackage = pkg
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        panel?.let { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) }
        super.onDestroy()
    }

    fun tap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
            .build()
        main.post { dispatchGesture(g, null, null) }
    }

    fun back() { performGlobalAction(GLOBAL_ACTION_BACK) }

    private fun refreshToggle() {
        toggle?.text = when {
            !Bot.running -> "–"
            Bot.paused -> "▶"
            else -> "⏸"
        }
    }

    @SuppressLint("ClickableViewAccessibility", "SetTextI18n")
    private fun showPanel() {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val dp = resources.displayMetrics.density
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding((6 * dp).toInt(), (2 * dp).toInt(), (6 * dp).toInt(), (2 * dp).toInt())
            background = GradientDrawable().apply { setColor(0xCC000000.toInt()); cornerRadius = 12 * dp }
            gravity = Gravity.CENTER_VERTICAL
        }
        toggle = Button(this).apply {
            text = "–"; textSize = 16f; minWidth = 0; minimumWidth = 0
            setOnClickListener {
                if (!Bot.running) { statusView?.text = "Start it from the TileBot app first"; return@setOnClickListener }
                Bot.paused = !Bot.paused
                Bot.setStatus(if (Bot.paused) "Paused" else "Running…")
            }
        }
        statusView = TextView(this).apply {
            text = "TileBot"; setTextColor(Color.WHITE); textSize = 11f
            maxWidth = (220 * dp).toInt(); setPadding((6 * dp).toInt(), 0, 0, 0)
        }
        root.addView(toggle); root.addView(statusView)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = (8 * dp).toInt(); y = (4 * dp).toInt() }

        // Drag the panel by its text if it's in the way.
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0
        statusView!!.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = ox + (e.rawX - sx).toInt(); lp.y = oy + (e.rawY - sy).toInt()
                    wm.updateViewLayout(root, lp)
                }
            }
            true
        }
        wm.addView(root, lp)
        panel = root
    }
}
