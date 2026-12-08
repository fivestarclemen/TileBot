package com.kelley.tilebot

import android.content.Context
import android.os.SystemClock
import android.util.Log

/** Shared state + the main play loop (runs on a background thread inside CaptureService). */
object Bot {
    const val GAME_PACKAGE = "com.sofish.tilemahjong.gp"
    private const val TAG = "TileBot"

    @Volatile var running = false
    @Volatile var paused = true
    @Volatile var status = "Idle"
        private set
    var onStatus: ((String) -> Unit)? = null

    // Settings (loaded from SharedPreferences)
    @Volatile var autoCloseAds = false
    @Volatile var tapDelayMs = 550L

    fun loadSettings(ctx: Context) {
        val p = ctx.getSharedPreferences("tilebot", Context.MODE_PRIVATE)
        autoCloseAds = p.getBoolean("autoAds", false)
        tapDelayMs = p.getLong("tapDelay", 550L)
    }

    fun setStatus(s: String) {
        if (s != status) Log.i(TAG, s)
        status = s
        onStatus?.invoke(s)
    }

    /** Main loop. grab() returns the latest screen as (pixels, width, height) or null. */
    fun loop(grab: () -> Triple<IntArray, Int, Int>?, notifyStuck: (String) -> Unit) {
        var notGameSince = 0L
        var adAttempt = 0
        var lastAdAction = 0L
        var stuckCount = 0
        var tapsThisLevel = 0

        while (running) {
            if (paused) { SystemClock.sleep(300); continue }
            val acc = BotAccessibilityService.instance
            if (acc == null) { setStatus("Accessibility service is off"); SystemClock.sleep(1000); continue }

            // Only ever act while the game (or an ad shown inside the game) is in front.
            if (acc.foregroundPackage != GAME_PACKAGE) {
                setStatus("Waiting for Tile Mahjong to be open…")
                SystemClock.sleep(700); continue
            }

            val frame = stableFrame(grab) ?: run { SystemClock.sleep(300); null } ?: continue

            if (!frame.gameScreen) {
                val now = SystemClock.uptimeMillis()
                if (notGameSince == 0L) { notGameSince = now; adAttempt = 0 }
                if (autoCloseAds && now - notGameSince > 5000 && now - lastAdAction > 4000) {
                    val (w, h) = grab()?.let { it.second to it.third } ?: (1080 to 2400)
                    when (adAttempt % 3) {
                        0 -> { setStatus("Ad/menu: pressing Back"); acc.back() }
                        1 -> { setStatus("Ad/menu: tapping top-right ✕"); acc.tap(w * 0.93f, h * 0.055f) }
                        2 -> { setStatus("Ad/menu: tapping top-left ✕"); acc.tap(w * 0.07f, h * 0.055f) }
                    }
                    adAttempt++; lastAdAction = now
                } else if (!autoCloseAds) {
                    setStatus("Waiting – close the ad / tap Next to continue")
                }
                SystemClock.sleep(500); continue
            }
            notGameSince = 0L

            when (val d = Solver.decide(frame)) {
                is Solver.Decision.Tap -> {
                    stuckCount = 0; tapsThisLevel++
                    setStatus("Tap #$tapsThisLevel: ${d.reason} (tray ${frame.tray.size}/7)")
                    acc.tap(d.tile.box.cx.toFloat(), d.tile.box.cy.toFloat())
                    SystemClock.sleep(tapDelayMs)
                }
                is Solver.Decision.Done -> {
                    if (tapsThisLevel > 0) setStatus("Level cleared! ($tapsThisLevel taps)")
                    tapsThisLevel = 0
                    SystemClock.sleep(800)
                }
                is Solver.Decision.Stuck -> {
                    stuckCount++
                    if (stuckCount >= 4) {
                        paused = true
                        setStatus("Paused: ${d.reason}. Use a booster, then press ▶")
                        notifyStuck(d.reason)
                        stuckCount = 0
                    } else SystemClock.sleep(600)
                }
            }
        }
        setStatus("Stopped")
    }

    /** Waits until two captures ~180 ms apart look the same (animations finished). */
    private fun stableFrame(grab: () -> Triple<IntArray, Int, Int>?): Frame? {
        var prev: Frame? = null
        val deadline = SystemClock.uptimeMillis() + 3000
        while (SystemClock.uptimeMillis() < deadline && running) {
            val g = grab() ?: return null
            val f = Vision.analyze(g.first, g.second, g.third)
            if (prev != null && prev.signature() == f.signature()) return f
            prev = f
            SystemClock.sleep(180)
        }
        return prev
    }
}
