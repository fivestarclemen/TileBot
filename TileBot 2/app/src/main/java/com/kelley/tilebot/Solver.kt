package com.kelley.tilebot

/**
 * Chooses which free tile to tap. The tray holds 7 tiles; three of a kind clear.
 * Strategy, in priority order (re-evaluated after every tap):
 *  1. Complete a triple: a type with 2 in the tray and 1 free on the board.
 *  2. Build toward a sure triple: 1 in tray + 2 free (needs 2 empty slots).
 *  3. Start a sure triple: 3 free of a type (needs 3 empty slots).
 *  4. Make a pair with what's in the tray (needs room to spare).
 *  5. Otherwise take a tile of the most common free type, keeping slots in reserve.
 * If none of these is safe, it returns null and the bot pauses so you can use a booster.
 */
object Solver {
    const val SLOTS = 7

    sealed class Decision {
        data class Tap(val tile: Tile, val reason: String) : Decision()
        data class Stuck(val reason: String) : Decision()
        object Done : Decision()
    }

    fun decide(frame: Frame): Decision {
        Vision.assignTypes(frame)
        val used = frame.tray.size
        if (frame.board.isEmpty()) return if (used == 0) Decision.Done else Decision.Stuck("No free tiles visible")

        val inTray = frame.tray.groupingBy { it.type }.eachCount()
        val free = frame.board.groupBy { it.type }
        fun c(t: Int) = inTray[t] ?: 0
        fun f(t: Int) = free[t]?.size ?: 0
        val empty = SLOTS - used

        // Among tiles of a type, prefer the top-most, left-most (tends to uncover stacked tiles first).
        fun pick(t: Int) = free[t]!!.minWith(compareBy({ it.box.y }, { it.box.x }))
        val typesByFree = free.keys.sortedByDescending { f(it) }

        // 1. complete a triple
        free.keys.firstOrNull { c(it) == 2 }?.let { return Decision.Tap(pick(it), "complete triple") }
        // 2. 1 in tray + 2 free
        if (empty >= 2) typesByFree.firstOrNull { c(it) == 1 && f(it) >= 2 }
            ?.let { return Decision.Tap(pick(it), "pair toward sure triple") }
        // 3. 3 free of a kind
        if (empty >= 3) typesByFree.firstOrNull { c(it) == 0 && f(it) >= 3 }
            ?.let { return Decision.Tap(pick(it), "start sure triple") }
        // 4. pair with a tray tile (leave >= 2 slots afterwards)
        if (empty >= 3) typesByFree.firstOrNull { c(it) == 1 }
            ?.let { return Decision.Tap(pick(it), "make pair") }
        // 5. new tile of the most common free type (leave >= 3 slots afterwards)
        if (empty >= 4) typesByFree.firstOrNull { c(it) == 0 }
            ?.let { return Decision.Tap(pick(it), "dig for more tiles") }
        // last resort: a pair with 2 slots left
        if (empty >= 2) typesByFree.firstOrNull { c(it) == 1 }
            ?.let { return Decision.Tap(pick(it), "risky pair") }
        return Decision.Stuck("No safe move (tray $used/7)")
    }
}
