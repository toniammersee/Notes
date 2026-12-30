package de.toniammersee.notes.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

fun segDist(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
    val dx = bx - ax; val dy = by - ay; val l2 = dx * dx + dy * dy
    val t = if (l2 == 0f) 0f else (((px - ax) * dx + (py - ay) * dy) / l2).coerceIn(0f, 1f)
    return hypot(px - ax - t * dx, py - ay - t * dy)
}

fun project(p: Pt, a: Pt, b: Pt): Pt {
    val d = b - a; val l2 = d.x * d.x + d.y * d.y
    if (l2 == 0f) return a
    return a + d * (((p.x - a.x) * d.x + (p.y - a.y) * d.y) / l2).coerceIn(0f, 1f)
}

fun inPolygon(x: Float, y: Float, poly: FloatArray): Boolean {
    var inside = false; val n = poly.size / 2; var j = n - 1
    for (i in 0 until n) {
        val ax = poly[2 * i]; val ay = poly[2 * i + 1]; val bx = poly[2 * j]; val by = poly[2 * j + 1]
        if ((ay > y) != (by > y) && x < (bx - ax) * (y - ay) / (by - ay) + ax) inside = !inside
        j = i
    }
    return inside
}

/** Drehen und Skalieren um [px],[py], danach Verschieben. [angle] im Bogenmaß. */
data class Xf(val px: Float, val py: Float, val tx: Float = 0f, val ty: Float = 0f, val scale: Float = 1f, val angle: Float = 0f) {
    private val c = cos(angle); private val s = sin(angle)
    val degrees get() = angle * 180f / PI.toFloat()
    val identity get() = tx == 0f && ty == 0f && scale == 1f && angle == 0f
    fun x(x: Float, y: Float) = px + tx + (x - px) * scale * c - (y - py) * scale * s
    fun y(x: Float, y: Float) = py + ty + (x - px) * scale * s + (y - py) * scale * c
}

fun Stroke.transformed(f: Xf) = with(xy = FloatArray(xy.size) { i -> if (i % 2 == 0) f.x(xy[i], xy[i + 1]) else f.y(xy[i - 1], xy[i]) }, width = width * f.scale)
fun TextBox.transformed(f: Xf) = copy(x = f.x(x, y), y = f.y(x, y), size = size * f.scale)
fun ImageBox.transformed(f: Xf): ImageBox {
    val cx = f.x(x + w / 2, y + h / 2); val cy = f.y(x + w / 2, y + h / 2); val nw = w * f.scale; val nh = h * f.scale
    return copy(x = cx - nw / 2, y = cy - nh / 2, w = nw, h = nh, rot = rot + f.degrees)
}

fun Stroke.hit(x: Float, y: Float, r: Float): Boolean {
    val reach = r + width / 2
    if (!box.grow(reach).has(x, y)) return false
    if (n == 1) return hypot(xy[0] - x, xy[1] - y) <= reach
    for (i in 0 until n - 1) if (segDist(x, y, xy[2 * i], xy[2 * i + 1], xy[2 * i + 2], xy[2 * i + 3]) <= reach) return true
    return false
}

/** Schneidet den Kreis aus dem Strich heraus und gibt die Reste zurück (genauer Radierer). */
fun Stroke.cut(x: Float, y: Float, r: Float): List<Stroke> {
    if (!hit(x, y, r)) return listOf(this)
    val reach = r + width / 2; val step = max(1.5f, r / 3)
    val out = ArrayList<Stroke>(); val px = FloatList(); val pp = FloatList()
    fun flush() { if (px.size >= 4) out += with(xy = px.toArray(), pr = if (pr != null) pp.toArray() else null); px.clear(); pp.clear() }
    fun put(a: Float, b: Float, q: Float) { if (hypot(a - x, b - y) <= reach) flush() else { px.add(a); px.add(b); pp.add(q) } }
    for (i in 0 until n) {
        val ax = xy[2 * i]; val ay = xy[2 * i + 1]; val q0 = pr?.getOrNull(i) ?: .5f
        put(ax, ay, q0)
        if (i < n - 1) {
            val bx = xy[2 * i + 2]; val by = xy[2 * i + 3]; val q1 = pr?.getOrNull(i + 1) ?: .5f
            // Nur in der Nähe des Schnitts verdichten, sonst wächst der Strich unnötig
            if (segDist(x, y, ax, ay, bx, by) <= reach) { val k = (hypot(bx - ax, by - ay) / step).toInt(); for (j in 1..k) { val t = j.toFloat() / (k + 1); put(ax + (bx - ax) * t, ay + (by - ay) * t, q0 + (q1 - q0) * t) } }
        }
    }
    flush()
    return out
}

class FloatList(cap: Int = 64) {
    private var a = FloatArray(cap); var size = 0; private set
    fun add(v: Float) { if (size == a.size) a = a.copyOf(size * 2); a[size++] = v }
    operator fun get(i: Int) = a[i]
    operator fun set(i: Int, v: Float) { a[i] = v }
    fun clear() { size = 0 }
    fun toArray() = a.copyOf(size)
}

enum class Shape(val label: String) { LINE("Linie"), ARROW("Pfeil"), RECT("Rechteck"), ELLIPSE("Kreis"), TRIANGLE("Dreieck") }

/** Zwischenpunkte entlang der Kanten, sonst rundet das Glätten beim Zeichnen die Ecken ab. */
fun densify(p: FloatArray, step: Float = 6f): FloatArray {
    val o = FloatList(p.size * 4); val n = p.size / 2
    for (i in 0 until n - 1) {
        val ax = p[2 * i]; val ay = p[2 * i + 1]; val bx = p[2 * i + 2]; val by = p[2 * i + 3]; val k = (hypot(bx - ax, by - ay) / step).toInt()
        o.add(ax); o.add(ay); for (j in 1..k) { val t = j.toFloat() / (k + 1); o.add(ax + (bx - ax) * t); o.add(ay + (by - ay) * t) }
    }
    o.add(p[p.size - 2]); o.add(p[p.size - 1]); return o.toArray()
}

fun shapeXY(kind: Shape, ax: Float, ay: Float, bx: Float, by: Float): FloatArray {
    val l = min(ax, bx); val r = max(ax, bx); val t = min(ay, by); val b = max(ay, by); val mx = (l + r) / 2
    return when (kind) {
        Shape.LINE -> floatArrayOf(ax, ay, bx, by)
        Shape.ARROW -> {
            val len = hypot(bx - ax, by - ay); if (len < 1f) return floatArrayOf(ax, ay, bx, by)
            val ux = (bx - ax) / len; val uy = (by - ay) / len; val hd = min(44f, len * .4f); val c = cos(.5f); val s = sin(.5f)
            densify(floatArrayOf(ax, ay, bx, by, bx - (ux * c - uy * s) * hd, by - (ux * s + uy * c) * hd, bx, by, bx - (ux * c + uy * s) * hd, by - (-ux * s + uy * c) * hd))
        }
        Shape.RECT -> densify(floatArrayOf(l, t, r, t, r, b, l, b, l, t))
        Shape.TRIANGLE -> densify(floatArrayOf(mx, t, r, b, l, b, mx, t))
        Shape.ELLIPSE -> { val cy = (t + b) / 2; val rx = (r - l) / 2; val ry = (b - t) / 2; FloatArray(146) { i -> val a = 2 * PI * (i / 2) / 72; if (i % 2 == 0) (mx + rx * cos(a)).toFloat() else (cy + ry * sin(a)).toFloat() } }
    }
}

/** Macht aus einem Freihandstrich eine Linie, ein Rechteck, ein Dreieck oder eine Ellipse; null = keine Form. */
fun recognize(p: FloatArray): FloatArray? {
    val n = p.size / 2; if (n < 6) return null
    val fx = p[0]; val fy = p[1]; val lx = p[p.size - 2]; val ly = p[p.size - 1]
    var len = 0f; for (i in 1 until n) len += hypot(p[2 * i] - p[2 * i - 2], p[2 * i + 1] - p[2 * i - 1])
    if (len < 60f) return null
    val chord = hypot(lx - fx, ly - fy)
    if (chord / len > .8f) {
        var dev = 0f; for (i in 0 until n) dev = max(dev, abs((lx - fx) * (p[2 * i + 1] - fy) - (ly - fy) * (p[2 * i] - fx)) / chord)
        if (dev >= .08f * chord) return null
        // fast waagerecht oder senkrecht: einrasten
        val a = abs(atan2(ly - fy, lx - fx)) * 180 / PI.toFloat()
        return when { a < 3f || a > 177f -> floatArrayOf(fx, fy, lx, fy); abs(a - 90) < 3f -> floatArrayOf(fx, fy, fx, ly); else -> floatArrayOf(fx, fy, lx, ly) }
    }
    if (chord > .3f * len) return null
    var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
    for (i in 0 until n) { l = min(l, p[2 * i]); r = max(r, p[2 * i]); t = min(t, p[2 * i + 1]); b = max(b, p[2 * i + 1]) }
    val w = r - l; val h = b - t; if (w < 40f || h < 40f) return null
    val tol = .14f * min(w, h)
    if ((0 until n).all { min(min(p[2 * it] - l, r - p[2 * it]), min(p[2 * it + 1] - t, b - p[2 * it + 1])) <= tol }) return shapeXY(Shape.RECT, l, t, r, b)
    val rs = (0 until n).map { val dx = (p[2 * it] - (l + r) / 2) / (w / 2); val dy = (p[2 * it + 1] - (t + b) / 2) / (h / 2); sqrt(dx * dx + dy * dy).toDouble() }
    val m = rs.average(); val sd = sqrt(rs.map { (it - m) * (it - m) }.average())
    if (abs(m - 1) < .2 && sd < .18) return shapeXY(Shape.ELLIPSE, l, t, r, b)
    return triangle(p, n, len)
}

/** Dreieck: die drei Ecken mit größter Fläche; alle Punkte müssen nah an den Seiten liegen. */
private fun triangle(p: FloatArray, n: Int, len: Float): FloatArray? {
    val st = max(1, n / 40); val idx = (0 until n step st).toList(); var best = 0f; var tr: IntArray? = null
    for (i in idx.indices) for (j in i + 1 until idx.size) for (k in j + 1 until idx.size) {
        val a = 2 * idx[i]; val b = 2 * idx[j]; val c = 2 * idx[k]
        val s = abs((p[b] - p[a]) * (p[c + 1] - p[a + 1]) - (p[c] - p[a]) * (p[b + 1] - p[a + 1])); if (s > best) { best = s; tr = intArrayOf(a, b, c) }
    }
    val (a, b, c) = tr ?: return null
    val tol = len * .04f
    for (i in 0 until n) { val x = p[2 * i]; val y = p[2 * i + 1]
        if (min(segDist(x, y, p[a], p[a + 1], p[b], p[b + 1]), min(segDist(x, y, p[b], p[b + 1], p[c], p[c + 1]), segDist(x, y, p[c], p[c + 1], p[a], p[a + 1]))) > tol) return null }
    return densify(floatArrayOf(p[a], p[a + 1], p[b], p[b + 1], p[c], p[c + 1], p[a], p[a + 1]))
}

/** Beruhigt zittrige Striche. */
fun Stroke.smoothed(passes: Int = 4): Stroke {
    if (n < 4) return this
    val x = FloatList(); val q = FloatList()
    for (i in 0 until n) {
        val ax = xy[2 * i]; val ay = xy[2 * i + 1]; val p0 = pr?.getOrNull(i) ?: .5f; x.add(ax); x.add(ay); q.add(p0)
        if (i < n - 1) { val bx = xy[2 * i + 2]; val by = xy[2 * i + 3]; val p1 = pr?.getOrNull(i + 1) ?: .5f; val k = (hypot(bx - ax, by - ay) / 4f).toInt()
            for (j in 1..k) { val t = j.toFloat() / (k + 1); x.add(ax + (bx - ax) * t); x.add(ay + (by - ay) * t); q.add(p0 + (p1 - p0) * t) } }
    }
    var a = x.toArray(); var p = q.toArray(); val m = p.size
    repeat(passes) { val na = a.copyOf(); val np = p.copyOf(); for (i in 1 until m - 1) { for (d in 0..1) na[2 * i + d] = (a[2 * i - 2 + d] + 2 * a[2 * i + d] + a[2 * i + 2 + d]) / 4; np[i] = (p[i - 1] + 2 * p[i] + p[i + 1]) / 4 }; a = na; p = np }
    return thin(with(xy = a, pr = if (pr != null) p else null), 2.5f)
}

/** Entfernt Punkte, die dichter als [d] liegen. */
fun thin(s: Stroke, d: Float = 1f): Stroke {
    if (s.n < 4) return s
    val x = FloatList(s.xy.size); val q = FloatList(s.n); var lx = s.xy[0]; var ly = s.xy[1]
    x.add(lx); x.add(ly); q.add(s.pr?.getOrNull(0) ?: .5f)
    for (i in 1 until s.n) { val a = s.xy[2 * i]; val b = s.xy[2 * i + 1]; if (i == s.n - 1 || hypot(a - lx, b - ly) >= d) { x.add(a); x.add(b); q.add(s.pr?.getOrNull(i) ?: .5f); lx = a; ly = b } }
    return s.with(xy = x.toArray(), pr = if (s.pr != null) q.toArray() else null)
}

/** Neigung der Schreibrichtung im Bogenmaß; null, wenn die Striche keine Zeile bilden. */
fun lineAngle(l: List<Stroke>): Float? {
    var mx = 0.0; var my = 0.0; var c = 0
    l.forEach { s -> for (i in 0 until s.n) { mx += s.xy[2 * i]; my += s.xy[2 * i + 1]; c++ } }
    if (c < 4) return null
    mx /= c; my /= c; var xx = 0.0; var yy = 0.0; var xy = 0.0
    l.forEach { s -> for (i in 0 until s.n) { val dx = s.xy[2 * i] - mx; val dy = s.xy[2 * i + 1] - my; xx += dx * dx; yy += dy * dy; xy += dx * dy } }
    if (xx + yy < 1) return null
    val a = (.5 * atan2(2 * xy, xx - yy)).toFloat()
    return if (abs(a) <= .61f) a else null
}

/* Druckverhalten aus der alten App: Grundbreite × (0,4 + 1,2 × Druck); dicker folgt schnell, dünner langsam. */
fun pressureWidth(base: Float, p: Float) = base * (.4f + 1.2f * p.coerceIn(0f, 1f))
const val PRESS_UP = .55f
const val PRESS_DOWN = .10f
fun smoothPressure(p: FloatArray): FloatArray { var c = p[0]; return FloatArray(p.size) { c += (p[it] - c) * (if (p[it] > c) PRESS_UP else PRESS_DOWN); c } }
