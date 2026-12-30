package de.toniammersee.notes.ink

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import de.toniammersee.notes.core.*
import kotlin.math.max

const val MARKER_ALPHA = .35f
const val PAPER_DARK = 0xFF17151F.toInt()

fun FloatArray.inkPath(): Path = Path().also { p ->
    if (isEmpty()) return@also
    p.moveTo(this[0], this[1])
    if (size == 2) { p.lineTo(this[0] + .01f, this[1]); return@also }
    for (i in 2 until size step 2) p.quadTo(this[i - 2], this[i - 1], (this[i - 2] + this[i]) / 2, (this[i - 1] + this[i + 1]) / 2)
    p.lineTo(this[size - 2], this[size - 1])
}

/** Auf dunklem Papier werden dunkle Farben aufgehellt: Schwarz wird Weiß, die Farbe bleibt erkennbar. */
fun inkColor(c: Int, dark: Boolean): Int {
    if (!dark) return c
    val hsv = FloatArray(3); Color.colorToHSV(c, hsv)
    val lum = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
    if (lum > 130) return c
    if (hsv[1] < .25f) { val v = 255 - lum / 2; return Color.argb(Color.alpha(c), v, v, v) }
    hsv[2] = max(hsv[2], .95f); hsv[1] = minOf(hsv[1], .58f)
    return Color.HSVToColor(Color.alpha(c), hsv)
}

/** Zeichnet Striche. Nicht threadsicher: jeder Thread braucht ein eigenes Exemplar. */
class InkPainter {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }

    fun draw(c: Canvas, s: Stroke, dark: Boolean = false, alpha: Float = 1f) {
        val xy = s.xy; if (xy.isEmpty()) return
        p.pathEffect = null; p.strokeCap = Paint.Cap.ROUND; p.color = inkColor(s.color, dark && s.kind != PenKind.HIGHLIGHTER); p.alpha = (255 * alpha).toInt()
        when {
            s.kind == PenKind.HIGHLIGHTER -> { p.alpha = (255 * MARKER_ALPHA * alpha).toInt(); p.strokeCap = Paint.Cap.SQUARE; p.strokeWidth = s.width; c.drawPath(xy.inkPath(), p) }
            s.pressure -> pressure(c, xy, smoothPressure(s.pr!!), s.width)
            else -> {
                p.strokeWidth = s.width
                p.pathEffect = when (s.dash) { 1 -> DashPathEffect(floatArrayOf(s.width * 4 + 6, s.width * 3 + 6), 0f); 2 -> DashPathEffect(floatArrayOf(.1f, s.width * 2.4f + 4), 0f); else -> null }
                c.drawPath(xy.inkPath(), p)
            }
        }
    }

    /** Abschnitte mit fast gleicher Breite werden zu einem Pfad zusammengefasst. Kurven laufen durch die Mittelpunkte. */
    private fun pressure(c: Canvas, xy: FloatArray, pr: FloatArray, base: Float) {
        val n = pr.size
        if (n == 1) { p.strokeWidth = pressureWidth(base, pr[0]); c.drawPoint(xy[0], xy[1], p); return }
        fun w(i: Int) = Math.round(pressureWidth(base, (pr[i - 1] + pr[i]) / 2) * 4) / 4f
        fun mx(i: Int) = (xy[2 * i - 2] + xy[2 * i]) / 2
        fun my(i: Int) = (xy[2 * i - 1] + xy[2 * i + 1]) / 2
        var cur = w(1); val path = Path(); path.moveTo(xy[0], xy[1]); path.lineTo(mx(1), my(1))
        for (i in 2 until n) {
            val nw = w(i)
            if (nw != cur) { p.strokeWidth = cur; c.drawPath(path, p); cur = nw; path.rewind(); path.moveTo(mx(i - 1), my(i - 1)) }
            path.quadTo(xy[2 * i - 2], xy[2 * i - 1], mx(i), my(i))
        }
        path.lineTo(xy[2 * n - 2], xy[2 * n - 1]); p.strokeWidth = cur; c.drawPath(path, p)
    }
}

/** Zeichnet und misst Textfelder. „Handschrift“ wackelt leicht, aber bei jedem Zeichnen gleich. */
object TextRender {
    private const val LINE = 1.25f
    private fun paint(t: TextBox, dark: Boolean) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(when (t.style) { TextStyle.NORMAL -> "sans-serif"; TextStyle.CURSIVE -> "cursive"; TextStyle.HAND -> "casual" }, if (t.bold) Typeface.BOLD else Typeface.NORMAL)
        textSize = t.size; color = inkColor(t.color, dark)
    }
    private fun rnd(i: Int, c: Char, salt: Int): Float { var h = (i * 73856093) xor (c.code * 19349663) xor (salt * 83492791); h = h xor (h ushr 13); h *= 1274126177; h = h xor (h ushr 16); return (h and 0xFFFF) / 65535f }
    private fun adv(p: Paint, c: Char, i: Int) = p.measureText(c.toString()) * (1 + (rnd(i, c, 3) - .5f) * .08f)
    private fun width(p: Paint, l: String, hand: Boolean): Float { if (!hand) return p.measureText(l); var w = 0f; l.forEachIndexed { i, c -> w += adv(p, c, i) }; return w }

    fun box(t: TextBox): Box { val p = paint(t, false); val l = t.text.split("\n"); return Box(t.x, t.y, t.x + max(l.maxOf { width(p, it, t.style == TextStyle.HAND) }, t.size), t.y + l.size * t.size * LINE) }

    /** Bricht lange Zeilen so um, dass sie in [w] passen. */
    fun wrap(t: TextBox, w: Float): TextBox {
        val p = paint(t, false)
        val out = t.text.split("\n").flatMap { line ->
            val r = ArrayList<String>(); var cur = ""
            line.split(" ").forEach { word -> val n = if (cur.isEmpty()) word else "$cur $word"; if (cur.isNotEmpty() && width(p, n, t.style == TextStyle.HAND) > w) { r += cur; cur = word } else cur = n }
            r += cur; r
        }
        return t.copy(text = out.joinToString("\n"))
    }

    fun draw(c: Canvas, t: TextBox, dark: Boolean = false) {
        val p = paint(t, dark); var y = t.y + t.size * .9f; val hand = t.style == TextStyle.HAND
        t.text.split("\n").forEach { line ->
            if (hand) { var x = t.x; line.forEachIndexed { i, ch -> val a = adv(p, ch, i); val dy = (rnd(i, ch, 1) - .5f) * t.size * .12f; p.textSize = t.size * (.95f + rnd(i, ch, 4) * .1f); c.save(); c.rotate((rnd(i, ch, 2) - .5f) * 6, x, y + dy); c.drawText(ch.toString(), x, y + dy, p); c.restore(); p.textSize = t.size; x += a } }
            else c.drawText(line, t.x, y, p)
            if (t.underline) c.drawLine(t.x, y + t.size * .14f, t.x + width(p, line, hand), y + t.size * .14f, Paint(p).apply { strokeWidth = max(1.5f, t.size * .06f) })
            y += t.size * LINE
        }
    }
}

/** Liefert Bilder und PDF-Seiten zum Zeichnen; blockiert, also nur im Hintergrund benutzen. */
interface Assets {
    fun image(file: String): Bitmap?
    /** PDF-Seite, die mindestens [widthPx] breit ist */
    fun pdf(ref: PdfRef, widthPx: Int): Bitmap?
    /** Ausschnitt [view] einer PDF-Seite (in Seiteneinheiten) in genau der Auflösung [scale] */
    fun pdfPart(ref: PdfRef, view: Box, scale: Float): Bitmap?
}

class PageRenderer(private val assets: Assets) {
    private val ink = InkPainter()
    private val img = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }

    /** Zeichnet die Seite in Seiteneinheiten. [scale] = Pixel pro Einheit (für die Schärfe der PDF), [clip] = nur dieser Ausschnitt,
     *  [view] = sichtbarer Ausschnitt beim Hineinzoomen: dann wird die PDF nur dort, aber gestochen scharf gerendert. */
    fun draw(c: Canvas, pg: Page, dark: Boolean, scale: Float, clip: Box? = null, background: Boolean = true, view: Box? = null) {
        val d = dark && pg.pdf == null
        c.save()
        if (clip != null) c.clipRect(clip.l, clip.t, clip.r, clip.b) else c.clipRect(0f, 0f, PAGE_W, pg.h)
        if (background) {
            c.drawColor(if (d) PAPER_DARK else Color.WHITE)
            if (pg.pdf != null && view != null) assets.pdfPart(pg.pdf, view, scale)?.let { c.drawBitmap(it, null, RectF(view.l, view.t, view.r, view.b), img) }
            else if (pg.pdf != null) assets.pdf(pg.pdf, (PAGE_W * scale).toInt())?.let { c.drawBitmap(it, null, RectF(0f, 0f, PAGE_W, pg.h), img) }
            else Templates.layers(pg.paper, pg.h).forEach { l ->
                line.color = l.color; line.alpha = if (d) 70 else 255; line.strokeWidth = l.width
                if (l.lines.isNotEmpty()) c.drawLines(l.lines, line)
                if (l.dots.isNotEmpty()) c.drawPoints(l.dots, line)
            }
        }
        pg.images.forEach { drawImage(c, it) }
        for (marker in listOf(true, false)) for (s in pg.strokes) if ((s.kind == PenKind.HIGHLIGHTER) == marker && (clip == null || s.ink.hits(clip))) ink.draw(c, s, d)
        pg.texts.forEach { TextRender.draw(c, it, d) }
        c.restore()
    }

    fun drawImage(c: Canvas, i: ImageBox) {
        val b = assets.image(i.file) ?: return
        c.save(); if (i.rot != 0f) c.rotate(i.rot, i.x + i.w / 2, i.y + i.h / 2)
        c.drawBitmap(b, null, RectF(i.x, i.y, i.x + i.w, i.y + i.h), img); c.restore()
    }

    fun bitmap(pg: Page, dark: Boolean, widthPx: Int): Bitmap {
        val s = widthPx / PAGE_W
        val b = Bitmap.createBitmap(widthPx, max(1, Math.round(pg.h * s)), Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.scale(s, s); draw(c, pg, dark, s); return b
    }

    /** Ausschnitt mit Rand auf weißem Grund, für Karteikarten und „Als Bild teilen“. */
    fun snippet(pg: Page, box: Box, widthPx: Int = 1000): Bitmap {
        val b = box.grow(18f); val s = minOf(widthPx / b.w, 1600f / b.h, 3f)
        val bmp = Bitmap.createBitmap(max(8, (b.w * s).toInt()), max(8, (b.h * s).toInt()), Bitmap.Config.ARGB_8888); val c = Canvas(bmp)
        c.drawColor(Color.WHITE); c.scale(s, s); c.translate(-b.l, -b.t); draw(c, pg, false, s, b, pg.pdf != null); return bmp
    }

    /** Bereich, der sich zwischen [old] und [new] geändert hat; null = alles, leere Box = nichts. */
    fun dirty(old: Page, new: Page): Box? {
        if (old.id != new.id || old.h != new.h || old.paper != new.paper || old.pdf != new.pdf) return null
        var d: Box? = null
        fun add(b: Box) { d = d?.or(b) ?: b }
        diff(old.strokes, new.strokes) { add(it.ink) }
        if (old.texts != new.texts) { val a = old.texts.toSet(); val b = new.texts.toSet(); ((a - b) + (b - a)).forEach { add(TextRender.box(it).grow(it.size)) }; if (d == null) return null }
        if (old.images != new.images) { val a = old.images.toSet(); val b = new.images.toSet(); ((a - b) + (b - a)).forEach { val r = (it.w + it.h) / 2; add(Box(it.x + it.w / 2 - r, it.y + it.h / 2 - r, it.x + it.w / 2 + r, it.y + it.h / 2 + r)) }; if (d == null) return null }
        return d ?: NONE
    }
    companion object { val NONE = Box(0f, 0f, 0f, 0f) }
}

inline fun diff(a: List<Stroke>, b: List<Stroke>, f: (Stroke) -> Unit) {
    if (a === b) return
    var i = 0; val m = minOf(a.size, b.size); while (i < m && a[i] === b[i]) i++
    var ea = a.size; var eb = b.size; while (ea > i && eb > i && a[ea - 1] === b[eb - 1]) { ea--; eb-- }
    val sa = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Stroke, Boolean>()); for (k in i until ea) sa += a[k]
    val sb = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Stroke, Boolean>()); for (k in i until eb) sb += b[k]
    for (s in sa) if (s !in sb) f(s)
    for (s in sb) if (s !in sa) f(s)
}
