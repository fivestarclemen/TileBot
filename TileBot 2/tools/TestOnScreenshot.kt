import com.kelley.tilebot.*
import javax.imageio.ImageIO
import java.io.File
fun main(args: Array<String>) {
    for (p in args) {
        val img = ImageIO.read(File(p)); val w = img.width; val h = img.height
        val px = img.getRGB(0, 0, w, h, null, 0, w)
        val t0 = System.nanoTime()
        val fr = Vision.analyze(px, w, h)
        val d = Solver.decide(fr)
        val ms = (System.nanoTime() - t0) / 1e6
        println("$p game=${fr.gameScreen} tray=${fr.tray.map{it.type}} board=${fr.board.size} types=${fr.board.map{it.type}} -> " +
            (if (d is Solver.Decision.Tap) "TAP (${d.tile.box.cx},${d.tile.box.cy}) type ${d.tile.type}: ${d.reason}" else d.toString()) + "  ${"%.0f".format(ms)}ms")
    }
}
