package de.toniammersee.notes.core

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.max

// ------------------------------------------------------------------ Formeln

object Formula {

    private sealed class N {
        class T(val s: String) : N()
        class Row(val l: List<N>) : N()
        class Frac(val n: N, val d: N) : N()
        class Sup(val b: N, val e: N) : N()
        class Sub(val b: N, val e: N) : N()
        class Sqrt(val r: N) : N()
    }

    private class Bx(val w: Float, val asc: Float, val desc: Float, val draw: (Canvas, Float, Float) -> Unit)

    private fun prep(s: String): String {
        var t = s
        listOf(
            "<=" to "≤", ">=" to "≥", "!=" to "≠", "+-" to "±", "->" to "→", "*" to "·",
            "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "theta" to "θ",
            "lambda" to "λ", "mu" to "μ", "sigma" to "σ", "omega" to "ω", "pi" to "π", "inf" to "∞",
        ).forEach { (a, b) -> t = t.replace(a, b) }
        return t
    }

    private class Parser(val s: String) {
        var i = 0
        fun row(stopAtParen: Boolean): N {
            val items = mutableListOf<N>()
            while (i < s.length) {
                if (s[i] == ')' && stopAtParen) break
                items += item()
            }
            return if (items.size == 1) items[0] else N.Row(items)
        }

        fun atom(): N {
            if (i >= s.length) return N.T("")
            val c = s[i]
            if (s.startsWith("sqrt(", i)) {
                i += 5
                val r = row(true); if (i < s.length) i++
                return N.Sqrt(r)
            }
            if (c == '(') {
                i++
                val r = row(true); if (i < s.length) i++
                return N.Row(listOf(N.T("("), r, N.T(")")))
            }
            if (c.isDigit()) {
                val st = i
                while (i < s.length && (s[i].isDigit() || s[i] == '.' || s[i] == ',')) i++
                return N.T(s.substring(st, i))
            }
            i++
            return N.T(c.toString())
        }

        fun strip(n: N): N =
            if (n is N.Row && n.l.size == 3 && (n.l[0] as? N.T)?.s == "(" && (n.l[2] as? N.T)?.s == ")") n.l[1] else n

        fun item(): N {
            var b = atom()
            while (i < s.length && (s[i] == '^' || s[i] == '_')) {
                val up = s[i] == '^'
                i++
                val e = strip(atom())
                b = if (up) N.Sup(b, e) else N.Sub(b, e)
            }
            if (i < s.length && s[i] == '/') {
                i++
                var d = atom()
                while (i < s.length && (s[i] == '^' || s[i] == '_')) {
                    val up = s[i] == '^'; i++
                    val e = strip(atom()); d = if (up) N.Sup(d, e) else N.Sub(d, e)
                }
                return N.Frac(strip(b), strip(d))
            }
            return b
        }
    }

    private fun layout(n: N, size: Float, color: Int): Bx {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color; typeface = android.graphics.Typeface.SERIF }
        when (n) {
            is N.T -> {
                val ops = "+-=<>≤≥≠±→·"
                val pad = if (n.s.length == 1 && n.s[0] in ops) size * 0.22f else 0f
                val w = paint.measureText(n.s) + 2 * pad
                val italic = n.s.length == 1 && n.s[0].isLetter()
                if (italic) paint.typeface = android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.ITALIC)
                return Bx(w, size * 0.78f, size * 0.25f) { c, x, y -> c.drawText(n.s, x + pad, y, paint) }
            }
            is N.Row -> {
                val parts = n.l.map { layout(it, size, color) }
                val w = parts.sumOf { it.w.toDouble() }.toFloat()
                return Bx(w, parts.maxOfOrNull { it.asc } ?: 0f, parts.maxOfOrNull { it.desc } ?: 0f) { c, x, y ->
                    var cx = x
                    parts.forEach { it.draw(c, cx, y); cx += it.w }
                }
            }
            is N.Frac -> {
                val a = layout(n.n, size * 0.9f, color)
                val d = layout(n.d, size * 0.9f, color)
                val axis = size * 0.3f
                val gap = size * 0.12f
                val w = max(a.w, d.w) + size * 0.3f
                val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; strokeWidth = max(1.5f, size * 0.06f) }
                return Bx(w, axis + gap + a.desc + a.asc, d.asc + d.desc + gap - axis) { c, x, y ->
                    c.drawLine(x + size * 0.05f, y - axis, x + w - size * 0.05f, y - axis, line)
                    a.draw(c, x + (w - a.w) / 2, y - axis - gap - a.desc)
                    d.draw(c, x + (w - d.w) / 2, y - axis + gap + d.asc)
                }
            }
            is N.Sup -> {
                val b = layout(n.b, size, color)
                val e = layout(n.e, size * 0.65f, color)
                val up = b.asc * 0.55f
                return Bx(b.w + e.w, max(b.asc, up + e.asc), max(b.desc, e.desc - up)) { c, x, y ->
                    b.draw(c, x, y); e.draw(c, x + b.w, y - up)
                }
            }
            is N.Sub -> {
                val b = layout(n.b, size, color)
                val e = layout(n.e, size * 0.65f, color)
                val dn = size * 0.22f
                return Bx(b.w + e.w, b.asc, max(b.desc, dn + e.desc)) { c, x, y ->
                    b.draw(c, x, y); e.draw(c, x + b.w, y + dn)
                }
            }
            is N.Sqrt -> {
                val r = layout(n.r, size, color)
                val lead = size * 0.55f
                val top = r.asc + size * 0.15f
                val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = color; style = Paint.Style.STROKE; strokeWidth = max(1.5f, size * 0.06f); strokeJoin = Paint.Join.ROUND
                }
                return Bx(r.w + lead + size * 0.1f, top + size * 0.05f, r.desc) { c, x, y ->
                    val p = Path().apply {
                        moveTo(x, y - size * 0.25f); lineTo(x + lead * 0.35f, y + r.desc * 0.3f)
                        lineTo(x + lead * 0.8f, y - top); lineTo(x + lead + r.w + size * 0.1f, y - top)
                    }
                    c.drawPath(p, line)
                    r.draw(c, x + lead, y)
                }
            }
        }
    }

    /** Rendert eine Formel (Schreibweise: a/b, x^2, x_1, sqrt(x), pi, alpha …) als transparentes Bild. */
    fun render(text: String, color: Int): Bitmap? {
        val src = prep(text.trim())
        if (src.isEmpty()) return null
        val node = Parser(src).row(false)
        val size = 72f
        val bx = layout(node, size, color)
        val pad = 14f
        val w = (bx.w + 2 * pad).toInt().coerceAtLeast(8)
        val h = (bx.asc + bx.desc + 2 * pad).toInt().coerceAtLeast(8)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bx.draw(Canvas(bmp), pad, pad + bx.asc)
        return bmp
    }
}
