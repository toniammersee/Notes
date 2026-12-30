package de.toniammersee.notes.core

/** Linien (x1,y1,x2,y2,…) und Punkte einer Papiervorlage mit gemeinsamer Farbe und Stärke. */
class PaperLayer(val color: Int, val width: Float, val lines: FloatArray = FloatArray(0), val dots: FloatArray = FloatArray(0))

object Templates {
    private const val MM = PAGE_W / 210f
    private val LINE = 0xFFB0BEC5.toInt(); private val GRID = 0xFFB4BBDD.toInt(); private val RED = 0xFFE57373.toInt(); private val DOT = 0xFF90A4AE.toInt()
    private val cache = HashMap<Pair<Paper, Float>, List<PaperLayer>>()

    @Synchronized fun layers(p: Paper, h: Float = PAGE_H): List<PaperLayer> = cache.getOrPut(p to h) { build(p, h) }

    private fun range(from: Float, to: Float, step: Float) = generateSequence(from) { it + step }.takeWhile { it <= to + .01f }.toList()
    private fun rows(from: Float, step: Float, h: Float, l: Float = 0f, r: Float = PAGE_W) = range(from, h, step).flatMap { listOf(l, it, r, it) }.toFloatArray()
    private fun cols(step: Float, h: Float) = range(0f, PAGE_W, step).flatMap { listOf(it, 0f, it, h) }.toFloatArray()
    private fun margin(h: Float) = PaperLayer(RED, 1.5f, floatArrayOf(130f, 0f, 130f, h))
    private fun lined(h: Float) = PaperLayer(LINE, 1.2f, rows(150f, 40f, h))
    private fun grid(h: Float) = PaperLayer(GRID, .9f, rows(0f, 5 * MM, h) + cols(5 * MM, h))

    private fun build(p: Paper, h: Float): List<PaperLayer> = when (p) {
        Paper.BLANK -> emptyList()
        Paper.LINED -> listOf(lined(h))
        Paper.LINED_MARGIN -> listOf(lined(h), margin(h))
        Paper.GRID -> listOf(grid(h))
        Paper.GRID_MARGIN -> listOf(grid(h), margin(h))
        Paper.GRID_MM -> listOf(PaperLayer(0xFFD7DEF0.toInt(), .5f, rows(0f, MM, h) + cols(MM, h)), PaperLayer(0xFFB0BCE0.toInt(), .8f, rows(0f, 5 * MM, h) + cols(5 * MM, h)), PaperLayer(0xFF8C9BD0.toInt(), 1.1f, rows(0f, 10 * MM, h) + cols(10 * MM, h)))
        Paper.DOTS -> listOf(PaperLayer(DOT, 3.2f, dots = range(5 * MM, h - 1, 5 * MM).flatMap { y -> range(5 * MM, PAGE_W - 1, 5 * MM).flatMap { x -> listOf(x, y) } }.toFloatArray()))
        Paper.CORNELL -> listOf(PaperLayer(LINE, 1.2f, rows(150f, 40f, h - 260f, 280f)), PaperLayer(RED, 1.6f, floatArrayOf(280f, 110f, 280f, h - 240f, 0f, 110f, PAGE_W, 110f, 0f, h - 240f, PAGE_W, h - 240f)))
        Paper.MUSIC -> listOf(PaperLayer(0xFF78909C.toInt(), 1.1f, range(120f, h - 100, 120f).flatMap { y -> (0..4).flatMap { k -> listOf(60f, y + k * 13f, PAGE_W - 60, y + k * 13f) } }.toFloatArray()))
    }
}
