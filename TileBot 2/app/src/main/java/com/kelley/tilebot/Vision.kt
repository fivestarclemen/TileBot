package com.kelley.tilebot

import kotlin.math.abs

/**
 * Pure-Kotlin screen analysis (no Android types, so it can be unit-tested on a PC).
 *
 * How it works, tuned on 1080x2400 screenshots of Tile Mahjong:
 *  - A FREE tile has a bright face of exactly ~RGB(243,247,245). Blocked tiles are gray (~171),
 *    so free tiles are found as connected blobs of that face colour.
 *  - Adjacent free tiles are separated by a thin dark outline, so each blob = one tile.
 *  - Tile identity = a 20x20 colour thumbnail of the face; same tiles differ by < 6,
 *    different tiles by > 28 (mean abs difference), so a threshold of 16 separates them.
 */
data class Box(val x: Int, val y: Int, val w: Int, val h: Int) {
    val cx get() = x + w / 2
    val cy get() = y + h / 2
}

class Tile(val box: Box, val feat: FloatArray) {
    var type: Int = -1
}

class Frame(
    val gameScreen: Boolean,
    val tray: List<Tile>,
    val board: List<Tile>,
) {
    /** Coarse fingerprint used to detect when animations have finished. */
    fun signature(): String =
        "${gameScreen}|${tray.size}|" + board.joinToString(";") { "${it.box.x / 12},${it.box.y / 12}" }
}

object Vision {
    // Colours (RGB)
    private const val FACE_R = 243; private const val FACE_G = 247; private const val FACE_B = 245
    private const val FACE_TOL = 8
    private const val SLOT_R = 14; private const val SLOT_G = 70; private const val SLOT_B = 53
    private const val SLOT_TOL = 22

    // Screen bands as a fraction of height (measured on a 1080x2400 screen)
    var trayTop = 0.13f
    var trayBottom = 0.21f
    var boardTop = 0.24f
    var boardBottom = 0.81f   // stops above the undo / hint / shuffle buttons and banner ad

    const val FEAT = 20
    const val SAME_TILE_THRESHOLD = 16f

    private fun r(p: Int) = (p shr 16) and 0xFF
    private fun g(p: Int) = (p shr 8) and 0xFF
    private fun b(p: Int) = p and 0xFF

    fun isFace(p: Int) =
        abs(r(p) - FACE_R) <= FACE_TOL && abs(g(p) - FACE_G) <= FACE_TOL && abs(b(p) - FACE_B) <= FACE_TOL

    private fun isSlot(p: Int) =
        abs(r(p) - SLOT_R) <= SLOT_TOL && abs(g(p) - SLOT_G) <= SLOT_TOL && abs(b(p) - SLOT_B) <= SLOT_TOL

    /** px = ARGB pixels, row-major, width w, height h. */
    fun analyze(px: IntArray, w: Int, h: Int): Frame {
        val s = w / 1080f
        val game = isGameScreen(px, w, h)
        val tray = findBlobs(px, w, (trayTop * h).toInt(), (trayBottom * h).toInt(),
            (85 * s).toInt(), (150 * s).toInt())
        val board = findBlobs(px, w, (boardTop * h).toInt(), (boardBottom * h).toInt(),
            (70 * s).toInt(), (210 * s).toInt())
        return Frame(
            game,
            tray.sortedBy { it.x }.map { Tile(it, feature(px, w, it)) },
            board.map { Tile(it, feature(px, w, it)) },
        )
    }

    /**
     * The tray is a row of 7 dark-green slots (or white tiles in them). We look for rows inside the
     * tray band where 3 slot positions (left, middle, right) are all slot-coloured or tile-coloured.
     */
    fun isGameScreen(px: IntArray, w: Int, h: Int): Boolean {
        val xs = intArrayOf(129, 541, 953).map { (it * w / 1080f).toInt() }
        var rows = 0
        for (y in (trayTop * h).toInt() until (trayBottom * h).toInt()) {
            if (xs.count { x -> val p = px[y * w + x]; isSlot(p) || isFace(p) } >= 2) rows++
        }
        return rows >= (50 * h / 2400f)
    }

    private fun findBlobs(px: IntArray, w: Int, y0: Int, y1: Int, minSize: Int, maxSize: Int): List<Box> {
        val bh = y1 - y0
        val seen = BooleanArray(w * bh)
        val stack = IntArray(w * bh)
        val out = ArrayList<Box>()
        for (yy in 0 until bh) for (xx in 0 until w) {
            val i = yy * w + xx
            if (seen[i] || !isFace(px[(yy + y0) * w + xx])) continue
            var sp = 0; stack[sp++] = i; seen[i] = true
            var minX = xx; var maxX = xx; var minY = yy; var maxY = yy; var count = 0
            while (sp > 0) {
                val c = stack[--sp]; count++
                val cx = c % w; val cy = c / w
                if (cx < minX) minX = cx; if (cx > maxX) maxX = cx
                if (cy < minY) minY = cy; if (cy > maxY) maxY = cy
                // 4-neighbours
                if (cx > 0) { val n = c - 1; if (!seen[n] && isFace(px[(cy + y0) * w + cx - 1])) { seen[n] = true; stack[sp++] = n } }
                if (cx < w - 1) { val n = c + 1; if (!seen[n] && isFace(px[(cy + y0) * w + cx + 1])) { seen[n] = true; stack[sp++] = n } }
                if (cy > 0) { val n = c - w; if (!seen[n] && isFace(px[(cy - 1 + y0) * w + cx])) { seen[n] = true; stack[sp++] = n } }
                if (cy < bh - 1) { val n = c + w; if (!seen[n] && isFace(px[(cy + 1 + y0) * w + cx])) { seen[n] = true; stack[sp++] = n } }
            }
            val bw = maxX - minX + 1; val bhh = maxY - minY + 1
            val aspect = bhh.toFloat() / bw
            val fill = count.toFloat() / (bw * bhh)
            if (bw in minSize..maxSize && bhh in minSize..(maxSize * 1.2f).toInt() &&
                aspect in 0.75f..1.3f && fill > 0.55f
            ) out.add(Box(minX, minY + y0, bw, bhh))
        }
        return out
    }

    /** 20x20 box-averaged RGB thumbnail of the inner 80% of the tile face. */
    fun feature(px: IntArray, w: Int, b: Box): FloatArray {
        val ix = (b.w * 0.1f).toInt(); val iy = (b.h * 0.1f).toInt()
        val x0 = b.x + ix; val y0 = b.y + iy; val x1 = b.x + b.w - ix; val y1 = b.y + b.h - iy
        val f = FloatArray(FEAT * FEAT * 3)
        for (j in 0 until FEAT) for (i in 0 until FEAT) {
            val ya = y0 + (y1 - y0) * j / FEAT; val yb = maxOf(ya + 1, y0 + (y1 - y0) * (j + 1) / FEAT)
            val xa = x0 + (x1 - x0) * i / FEAT; val xb = maxOf(xa + 1, x0 + (x1 - x0) * (i + 1) / FEAT)
            var sr = 0L; var sg = 0L; var sb = 0L; var n = 0
            for (y in ya until yb) for (x in xa until xb) {
                val p = px[y * w + x]; sr += r(p); sg += g(p); sb += b(p); n++
            }
            val k = (j * FEAT + i) * 3
            f[k] = sr.toFloat() / n; f[k + 1] = sg.toFloat() / n; f[k + 2] = sb.toFloat() / n
        }
        return f
    }

    fun distance(a: FloatArray, b: FloatArray): Float {
        var s = 0f
        for (i in a.indices) s += abs(a[i] - b[i])
        return s / a.size
    }

    /** Groups tray + board tiles into types (same picture = same type). */
    fun assignTypes(frame: Frame) {
        val reps = ArrayList<FloatArray>()
        for (t in frame.tray + frame.board) {
            var best = -1; var bestD = Float.MAX_VALUE
            for ((k, r) in reps.withIndex()) {
                val d = distance(t.feat, r)
                if (d < bestD) { bestD = d; best = k }
            }
            if (best >= 0 && bestD < SAME_TILE_THRESHOLD) t.type = best
            else { reps.add(t.feat); t.type = reps.size - 1 }
        }
    }
}
