package de.toniammersee.notes.data

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max
import kotlin.math.min

/** Dokument-Scanner: Papier zuschneiden, Schatten herausrechnen. Im Hintergrund aufrufen. */
object Scan {
    enum class Mode(val label: String) { DOC("Dokument"), BW("Schwarz-Weiß"), ORIGINAL("Original") }
    private fun lum(c: Int) = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000

    fun process(src: Bitmap, mode: Mode, crop: Boolean): Bitmap { val c = if (crop) autoCrop(src) else src; return when (mode) { Mode.ORIGINAL -> c; Mode.DOC -> enhance(c, false); Mode.BW -> enhance(c, true) } }

    /** Sucht das helle Papier und schneidet das Drumherum ab. Bei Unsicherheit bleibt das Bild unverändert. */
    private fun autoCrop(src: Bitmap): Bitmap {
        val sw = 160; val sh = max(1, (sw.toFloat() * src.height / src.width).toInt()); val px = IntArray(sw * sh)
        Bitmap.createScaledBitmap(src, sw, sh, true).getPixels(px, 0, sw, 0, 0, sw, sh); val g = IntArray(px.size) { lum(px[it]) }
        // Schwelle nach Otsu
        val hist = IntArray(256); g.forEach { hist[it]++ }; var all = 0L; for (i in 0..255) all += i.toLong() * hist[i]
        var wb = 0; var sb = 0L; var best = 0.0; var thr = 128
        for (t in 0..255) { wb += hist[t]; if (wb == 0) continue; val wf = g.size - wb; if (wf == 0) break; sb += t.toLong() * hist[t]; val d = sb.toDouble() / wb - (all - sb).toDouble() / wf; val v = wb.toDouble() * wf * d * d; if (v > best) { best = v; thr = t } }
        fun col(x: Int) = (0 until sh).count { g[it * sw + x] > thr }.toFloat() / sh
        fun row(y: Int) = (0 until sw).count { g[y * sw + it] > thr }.toFloat() / sw
        var l = 0; while (l < sw - 1 && col(l) < .45f) l++; var r = sw - 1; while (r > l && col(r) < .45f) r--; var t = 0; while (t < sh - 1 && row(t) < .45f) t++; var b = sh - 1; while (b > t && row(b) < .45f) b--
        if ((r - l + 1f) * (b - t + 1) / (sw * sh) !in .3f..0.97f) return src
        val fx = src.width.toFloat() / sw; val fy = src.height.toFloat() / sh; val pw = src.width / 100; val ph = src.height / 100
        val x0 = max(0, (l * fx).toInt() + pw); val y0 = max(0, (t * fy).toInt() + ph); val x1 = min(src.width, ((r + 1) * fx).toInt() - pw); val y1 = min(src.height, ((b + 1) * fy).toInt() - ph)
        return if (x1 - x0 < 50 || y1 - y0 < 50) src else Bitmap.createBitmap(src, x0, y0, x1 - x0, y1 - y0)
    }

    /** Schätzt die Helligkeit des Papiers (Schatten, Lampe) und rechnet sie heraus. */
    private fun enhance(src: Bitmap, bw: Boolean): Bitmap {
        val w = src.width; val h = src.height; val sw = max(8, w / 12); val sh = max(8, h / 12); val sp = IntArray(sw * sh)
        Bitmap.createScaledBitmap(src, sw, sh, true).getPixels(sp, 0, sw, 0, 0, sw, sh); val g = IntArray(sp.size) { lum(sp[it]) }
        // Maximum in der Umgebung: Tinte verschwindet, Papier bleibt
        val mx = IntArray(g.size) { i -> val x = i % sw; val y = i / sw; var m = 0; for (yy in max(0, y - 3)..min(sh - 1, y + 3)) for (xx in max(0, x - 3)..min(sw - 1, x + 3)) m = max(m, g[yy * sw + xx]); Color.rgb(m, m, m) }
        val bg = Bitmap.createScaledBitmap(Bitmap.createBitmap(mx, sw, sh, Bitmap.Config.ARGB_8888), w, h, true); val p = IntArray(w * h); val q = IntArray(w * h); src.getPixels(p, 0, w, 0, 0, w, h); bg.getPixels(q, 0, w, 0, 0, w, h)
        val lo = if (bw) .55f else .35f; val hi = if (bw) .92f else .95f; fun ch(c: Int, b: Float) = (((c / b - lo) / (hi - lo)).coerceIn(0f, 1f) * 255).toInt()
        for (i in p.indices) { val c = p[i]; val b = max(40, Color.red(q[i])).toFloat(); p[i] = if (bw) { val v = ch(lum(c), b); Color.rgb(v, v, v) } else Color.rgb(ch(Color.red(c), b), ch(Color.green(c), b), ch(Color.blue(c), b)) }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { setPixels(p, 0, w, 0, 0, w, h); setHasAlpha(false) }
    }
}
