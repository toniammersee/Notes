package de.toniammersee.notes.core

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Funktionsgraph mit Analyse (Nullstellen, Extrema, Wendepunkte) für Eingaben wie "x^3-3x" oder "sin(x)". */
object FunctionGraph {

    private fun f(expr: String, x: Double): Double? = Calc.eval(expr, deg = false, x = x)

    private fun fmt(v: Double): String {
        val r = Math.round(v * 1000.0) / 1000.0
        return Calc.fmt(if (r == 0.0) 0.0 else r)
    }

    private fun bisect(a0: Double, b0: Double, g: (Double) -> Double?): Double? {
        var a = a0
        var b = b0
        var ga = g(a) ?: return null
        val gb0 = g(b) ?: return null
        if (ga == 0.0) return a
        if (gb0 == 0.0) return b
        if (ga * gb0 > 0) return null
        repeat(60) {
            val m = (a + b) / 2
            val gm = g(m) ?: return null
            if (gm == 0.0) return m
            if (ga * gm < 0) b = m else { a = m; ga = gm }
        }
        return (a + b) / 2
    }

    private fun roots(xmin: Double, xmax: Double, g: (Double) -> Double?): List<Double> {
        val n = 1500
        val out = ArrayList<Double>()
        var px = xmin
        var pg = g(px)
        for (i in 1..n) {
            val x = xmin + (xmax - xmin) * i / n
            val gx = g(x)
            if (pg != null && gx != null && pg * gx <= 0 && !(pg == 0.0 && gx == 0.0)) {
                // Polstellen (Vorzeichenwechsel mit riesigen Werten) auslassen
                if (abs(pg) < 1e6 && abs(gx) < 1e6) {
                    bisect(px, x, g)?.let { r -> if (out.none { abs(it - r) < (xmax - xmin) * 1e-3 }) out += r }
                }
            }
            px = x; pg = gx
        }
        return out
    }

    class Analysis(val lines: List<String>)

    /** Gibt null zurück, wenn die Funktion nicht berechnet werden kann. */
    fun analyze(expr: String, xmin: Double, xmax: Double): Analysis? {
        if (expr.isBlank() || f(expr, (xmin + xmax) / 2) == null && f(expr, xmin + 0.123) == null) return null
        val h = (xmax - xmin) * 1e-4
        val d1: (Double) -> Double? = { x ->
            val a = f(expr, x + h); val b = f(expr, x - h)
            if (a == null || b == null) null else (a - b) / (2 * h)
        }
        val h2 = (xmax - xmin) * 2e-3
        val d2: (Double) -> Double? = { x ->
            val a = f(expr, x + h2); val b = f(expr, x - h2); val c = f(expr, x)
            if (a == null || b == null || c == null) null else (a - 2 * c + b) / (h2 * h2)
        }
        val lines = ArrayList<String>()
        lines += "f(x) = $expr"
        f(expr, 0.0)?.let { if (0.0 in xmin..xmax) lines += "y-Achsenabschnitt: f(0) = ${fmt(it)}" }
        val zs = roots(xmin, xmax) { x -> f(expr, x) }.take(8)
        lines += if (zs.isEmpty()) "Nullstellen: keine im Bereich" else "Nullstellen: " + zs.joinToString(", ") { "x ≈ ${fmt(it)}" }
        for (x in roots(xmin, xmax, d1).take(6)) {
            val y = f(expr, x) ?: continue
            val s = d2(x) ?: continue
            lines += when {
                s < -1e-6 -> "Hochpunkt: H(${fmt(x)} | ${fmt(y)})"
                s > 1e-6 -> "Tiefpunkt: T(${fmt(x)} | ${fmt(y)})"
                else -> "Terrassenpunkt: (${fmt(x)} | ${fmt(y)})"
            }
        }
        for (x in roots(xmin, xmax, d2).take(6)) {
            val y = f(expr, x) ?: continue
            lines += "Wendepunkt: W(${fmt(x)} | ${fmt(y)})"
        }
        return Analysis(lines)
    }

    internal fun niceStep(range: Double): Double {
        val raw = range / 6
        val p = 10.0.pow(floor(log10(raw)))
        val m = raw / p
        return p * (if (m < 1.5) 1 else if (m < 3.5) 2 else if (m < 7.5) 5 else 10)
    }

    /** Punkte aus Text wie "1|2; 3|-1" oder "(1|2) (3|4)". */
    fun parsePoints(text: String): List<Pair<Double, Double>> =
        Regex("""\(?\s*(-?[\d.,]+)\s*[|;/]\s*(-?[\d.,]+)\s*\)?""").findAll(text.replace(';', ' ').replace("|", "|"))
            .mapNotNull { m ->
                val a = m.groupValues[1].replace(',', '.').toDoubleOrNull()
                val b = m.groupValues[2].replace(',', '.').toDoubleOrNull()
                if (a != null && b != null) a to b else null
            }.toList()
}

/** Was in eine Seite eingefügt wird */
class Insert(val strokes: List<Stroke>, val texts: List<TextBox> = emptyList())

private fun ln(ax: Float, ay: Float, bx: Float, by: Float, c: Int, w: Float = 2.5f) = Stroke(floatArrayOf(ax, ay, bx, by), c, w)

fun functionGraph(expr: String, xmin: Double, xmax: Double, pts: List<Pair<Double, Double>>, analysis: Boolean, color: Int): Insert {
    val x0 = 90f; val y0 = 140f; val w = PAGE_W - 2 * x0; val h = 520f; val n = 500
    val samples = DoubleArray(n + 1) { i -> if (expr.isBlank()) Double.NaN else Calc.eval(expr, false, xmin + (xmax - xmin) * i / n) ?: Double.NaN }
    // Ausreißer (Polstellen) beim y-Bereich abschneiden
    val ys = (samples.filter { it.isFinite() } + pts.map { it.second } + 0.0).sorted()
    var lo = ys[(ys.size * .02).toInt()]; var hi = ys[min(ys.size - 1, (ys.size * .98).toInt())]
    if (pts.isNotEmpty()) { lo = min(lo, pts.minOf { it.second }); hi = max(hi, pts.maxOf { it.second }) }
    lo = min(lo, 0.0); hi = max(hi, 0.0); if (hi - lo < 1e-6) { lo = -5.0; hi = 5.0 }
    val pad = (hi - lo) * .12; val ymin = lo - pad; val ymax = hi + pad
    fun px(x: Double) = (x0 + (x - xmin) / (xmax - xmin) * w).toFloat()
    fun py(y: Double) = (y0 + h - (y - ymin) / (ymax - ymin) * h).toFloat()
    val st = ArrayList<Stroke>(); val tx = ArrayList<TextBox>()
    fun label(s: String, x: Float, y: Float, size: Float = 18f) { tx += TextBox(s, x, y, size, color) }
    val ax = if (0.0 in xmin..xmax) px(0.0) else x0; val ay = py(0.0)
    st += ln(x0, ay, x0 + w + 12, ay, color); st += ln(ax, y0 + h, ax, y0 - 12, color)
    st += ln(x0 + w - 6, ay - 8, x0 + w + 12, ay, color); st += ln(x0 + w - 6, ay + 8, x0 + w + 12, ay, color)
    st += ln(ax - 8, y0 + 6, ax, y0 - 12, color); st += ln(ax + 8, y0 + 6, ax, y0 - 12, color)
    label("x", x0 + w + 6, ay + 8, 22f); label("y", ax + 12, y0 - 30, 22f)
    val sx = FunctionGraph.niceStep(xmax - xmin); val sy = FunctionGraph.niceStep(ymax - ymin)
    var t = kotlin.math.ceil(xmin / sx) * sx
    while (t <= xmax + 1e-9) { if (abs(t) > sx * 1e-6) { st += ln(px(t), ay - 6, px(t), ay + 6, color, 2f); label(Calc.fmt(Math.round(t * 1000) / 1000.0), px(t) - 8, ay + 10) }; t += sx }
    t = kotlin.math.ceil(ymin / sy) * sy
    while (t <= ymax + 1e-9) { if (abs(t) > sy * 1e-6) { st += ln(ax - 6, py(t), ax + 6, py(t), color, 2f); label(Calc.fmt(Math.round(t * 1000) / 1000.0), ax + 10, py(t) - 10) }; t += sy }
    val run = FloatList()
    fun flush() { if (run.size >= 4) st += Stroke(run.toArray(), color, 4f); run.clear() }
    for (i in 0..n) {
        val y = samples[i]
        if (!y.isFinite() || y < ymin - pad || y > ymax + pad) { flush(); continue }
        val b = py(y).coerceIn(y0 - 6, y0 + h + 6)
        if (run.size > 0 && abs(b - run[run.size - 1]) > h * .6f) flush()
        run.add(px(xmin + (xmax - xmin) * i / n)); run.add(b)
    }
    flush()
    pts.forEach { (a, b) -> val x = px(a); val y = py(b); st += ln(x - 8, y - 8, x + 8, y + 8, color, 3f); st += ln(x - 8, y + 8, x + 8, y - 8, color, 3f); label("(${Calc.fmt(a)}|${Calc.fmt(b)})", x + 10, y - 26) }
    if (analysis && expr.isNotBlank()) FunctionGraph.analyze(expr, xmin, xmax)?.let { tx += TextBox(it.lines.joinToString("\n"), x0, y0 + h + 50, 24f, color) }
    return Insert(st, tx)
}

fun table(rows: Int, cols: Int, color: Int): Insert {
    val x0 = 90f; val y0 = 160f; val w = PAGE_W - 180; val rh = 60f
    return Insert((0..rows).map { ln(x0, y0 + it * rh, x0 + w, y0 + it * rh, color, 2f) } + (0..cols).map { ln(x0 + w * it / cols, y0, x0 + w * it / cols, y0 + rows * rh, color, 2f) })
}
