package com.kelley.tilebot

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val reqCapture = 42
    private lateinit var accStatus: TextView
    private lateinit var botStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
        val prefs = getSharedPreferences("tilebot", Context.MODE_PRIVATE)
        val pad = (16 * resources.displayMetrics.density).toInt()

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad * 2, pad, pad) }
        fun text(s: String, size: Float = 15f) = TextView(this).apply { text = s; textSize = size; setPadding(0, pad / 2, 0, pad / 2) }
        fun button(s: String, onClick: () -> Unit) = Button(this).apply { text = s; setOnClickListener { onClick() } }

        col.addView(text("TileBot for Tile Mahjong", 22f))
        col.addView(text("1. Turn on the TileBot accessibility service (it does the tapping)."))
        accStatus = text("")
        col.addView(accStatus)
        col.addView(button("Open Accessibility settings") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })

        col.addView(text("2. Options"))
        val ads = Switch(this).apply {
            text = "Try to close ads automatically (Back, then tap ✕ corners)"
            isChecked = prefs.getBoolean("autoAds", false)
            setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean("autoAds", on).apply(); Bot.autoCloseAds = on }
        }
        col.addView(ads)
        val delayLabel = text("")
        fun showDelay(ms: Long) { delayLabel.text = "Pause after each tap: $ms ms (raise this if it mis-taps)" }
        val savedDelay = prefs.getLong("tapDelay", 550L); showDelay(savedDelay)
        col.addView(delayLabel)
        col.addView(SeekBar(this).apply {
            max = 1250; progress = (savedDelay - 250).toInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val ms = 250L + p; showDelay(ms); prefs.edit().putLong("tapDelay", ms).apply(); Bot.tapDelayMs = ms
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })

        col.addView(text("3. Start, choose \"Entire screen\" (or the Tile Mahjong app) when asked, then open the game and a level."))
        col.addView(button("Start bot") {
            if (BotAccessibilityService.instance == null) {
                Toast.makeText(this, "Turn on the accessibility service first", Toast.LENGTH_LONG).show(); return@button
            }
            val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            @Suppress("DEPRECATION") startActivityForResult(mpm.createScreenCaptureIntent(), reqCapture)
        })
        col.addView(button("Stop bot") {
            startService(Intent(this, CaptureService::class.java).setAction(CaptureService.ACTION_STOP))
        })
        botStatus = text("")
        col.addView(botStatus)
        col.addView(text("While playing, use the small ▶/⏸ panel at the top-left of the screen to pause or resume. " +
                "Drag it by its text if it's in the way. If the tray gets too full to play safely, the bot pauses " +
                "and vibrates so you can use undo / hint / shuffle.", 13f))

        setContentView(ScrollView(this).apply { addView(col, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT) })
    }

    override fun onResume() {
        super.onResume()
        accStatus.text = if (BotAccessibilityService.instance != null) "✅ Accessibility service is on" else "❌ Accessibility service is off"
        botStatus.text = "Bot: ${Bot.status}"
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != reqCapture) return
        if (resultCode != RESULT_OK || data == null) {
            Toast.makeText(this, "Screen capture permission was denied", Toast.LENGTH_LONG).show(); return
        }
        val i = Intent(this, CaptureService::class.java)
            .putExtra(CaptureService.EXTRA_CODE, resultCode)
            .putExtra(CaptureService.EXTRA_DATA, data)
        startForegroundService(i)
        // Jump straight into the game if it's installed.
        packageManager.getLaunchIntentForPackage(Bot.GAME_PACKAGE)?.let { startActivity(it) }
    }
}
