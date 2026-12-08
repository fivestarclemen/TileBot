# TileBot: auto-player for Tile Mahjong (com.sofish.tilemahjong.gp)

TileBot runs entirely on your phone. It watches the screen, finds the free (bright white) tiles,
works out the safest move for the 7-slot tray, and taps it. It keeps going level after level.
Between levels it waits for you to close ads or tap Next, unless you turn on the ad toggle.

## Build & install (one time, about 15 minutes)
1. Install **Android Studio** (free) on a Mac or PC: https://developer.android.com/studio
2. Unzip this folder, then in Android Studio choose **File → Open** and pick the `TileBot` folder.
   Let it finish "Gradle sync". It downloads what it needs. If it offers to update Gradle or the
   Android plugin, say yes.
3. On the phone, turn on **Developer options**: Settings → About phone → tap *Build number* 7 times.
   Then in Developer options, turn on **USB debugging**.
4. Plug the phone in, pick it in the device dropdown at the top of Android Studio, and press **Run ▶**.
   TileBot installs and opens. You can unplug afterwards.

## Each time you play
1. Open **TileBot** and tap **Open Accessibility settings**. Find *TileBot* (sometimes under
   "Downloaded apps" / "Installed apps") and turn it on. You only need to do this once, but some phones
   switch it off after a restart. On Android 13+ you may first need to go to App info → ⋮ →
   **Allow restricted settings**.
2. Choose your options:
   - **Try to close ads automatically**: off by default. When on, if a non-game screen stays up for
     5 seconds, it presses Back, then tries tapping the top-right and top-left corners where ✕ buttons
     usually are, every 4 seconds. It's best-effort. Leave it off if you'd rather close ads yourself.
   - **Pause after each tap**: raise this if taps happen too fast during animations.
3. Tap **Start bot** and choose **Entire screen** (or the Tile Mahjong app) when Android asks to share.
   Tile Mahjong opens. Start a level and the bot starts playing.
4. Use the small **▶ / ⏸ panel** at the top-left of the screen to pause or resume. Drag it by its text
   if it's in the way. To stop completely, use **Stop** in the notification or in the app.

## How it decides
1. Complete a set of three if 2 are already in the tray.
2. Otherwise add to a tray tile when 2 more of it are free (a guaranteed set).
3. Otherwise start a set when 3 of a kind are free.
4. Otherwise make a pair, or take the most common free tile, while always keeping spare slots.
If no move is safe, it **pauses and vibrates** so you can use undo, hint or shuffle. Then press ▶.

## Safety rails
- It only taps while Tile Mahjong (or an ad showing inside it) is in front. Switch apps and it waits.
- It never taps outside the board, except for the optional ad-closing taps.

## If something's off
Detection was tuned on your 1080×2400 screenshots. Free tiles are the exact face colour
RGB(243,247,245). The screen areas are set as fractions of screen height in `Vision.kt`:
`trayTop/trayBottom` (0.13–0.21) and `boardTop/boardBottom` (0.24–0.81). If a future level uses a
different look, send a screenshot and these values can be adjusted.

`tools/TestOnScreenshot.kt` runs the same detection and solver on a PNG screenshot from a computer,
for debugging.
