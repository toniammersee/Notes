package de.toniammersee.notes.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import de.toniammersee.notes.data.Hamster
import java.time.LocalDate

private val paths = HashMap<String, Path>()
private fun DrawScope.p(d: String, c: Long, w: Float = 0f, a: Float = 1f) { val x = paths.getOrPut(d) { PathParser().parsePathString(d).toPath() }; if (w == 0f) drawPath(x, Color(c), a) else drawPath(x, Color(c), a, Stroke(w, cap = StrokeCap.Round)) }
private fun DrawScope.e(x: Float, y: Float, rx: Float, ry: Float, c: Long, a: Float = 1f) = drawOval(Color(c), Offset(x - rx, y - ry), Size(2 * rx, 2 * ry), a)
private fun DrawScope.b(x: Float, y: Float, w: Float, h: Float, r: Float, c: Long, a: Float = 1f) = drawRoundRect(Color(c), Offset(x, y), Size(w, h), CornerRadius(r), alpha = a)

/** Fell, Bauch, Schatten, Pfoten */
private val FUR = mapOf(
    "gold" to longArrayOf(0xFFE9A86B, 0xFFFBE6CC, 0xFFC9844A, 0xFFF3C9A0), "grau" to longArrayOf(0xFFA9A4A0, 0xFFECE8E3, 0xFF7D7772, 0xFFE9C9B8), "weiss" to longArrayOf(0xFFF1ECE4, 0xFFFFFFFF, 0xFFC9C0B4, 0xFFF6CFC4),
    "schoko" to longArrayOf(0xFF8A5A3C, 0xFFE7C9A8, 0xFF5E3A24, 0xFFD9A98A), "golden" to longArrayOf(0xFFF5C542, 0xFFFFF1B8, 0xFFC9961C, 0xFFFFD98A))
private val STAGES = listOf(1, 10, 20, 35, 50)
enum class Mood { HAPPY, CHEER, SAD, SLEEPY }

/** Dein Hamster aus Upcurve: gleiche Zeichnung, gleiches Fell, gleiche Kleidung und Stufe. */
@Composable fun Ham(h: Hamster, mood: Mood, m: Modifier = Modifier) = Canvas(m) { scale(size.minDimension / 120f, Offset.Zero) { ham(h, mood) } }

private fun DrawScope.ham(h: Hamster, mood: Mood) {
    val f = FUR[h.fur] ?: FUR.getValue("gold"); val B = f[0]; val C = f[1]; val D = f[2]; val P = f[3]; val K = 0xFF2B1D14
    val st = STAGES.indexOfLast { h.level >= it }.coerceAtLeast(0); val md = LocalDate.now().toString().drop(5)
    val out = when (md) { "12-24", "12-25", "12-26" -> "santa"; "12-31", "01-01" -> "party"; "10-31" -> "witch"; else -> h.out }
    if (out == "cape") { p("M34 50 Q60 44 86 50 L98 108 Q60 116 22 108 Z", 0xFFD8344A); p("M34 50 Q60 44 86 50", 0xFFA0202F, 3f) }
    e(60f, 113f, 30f + st * 2, 4.5f, 0xFF000000, .22f); e(46f, 107f, 9f, 5f, P); e(74f, 107f, 9f, 5f, P)
    val bw = 30f + st * 2.2f; e(60f, 81f, bw, 28f, B); if (st >= 3) e(60f, 74f, bw + 3, 17f, B); e(60f, 87f, 18f + st, 18f, C)
    if (st >= 4) p("M55 86 h4 M61 86 h4 M55 92 h4 M61 92 h4 M56 98 h3 M61 98 h3", D, 1.6f)
    if (st >= 2 && mood != Mood.SAD || mood == Mood.CHEER) {
        val t = 4 + maxOf(st, 1) * 1.3f; val sx = 60 - bw + 6
        for (k in listOf(1f, -1f)) withTransform({ scale(k, 1f, Offset(60f, 0f)) }) {
            p("M$sx 78 Q${sx - 14} 80 ${sx - 17} 70", B, t * 2); e(sx - 9, 73 - st * .3f, t * .95f + 1, t * .95f + 1, B); p("M${sx - 17} 70 L${sx - 17} 56", B, t * 1.6f); e(sx - 17, 53f, 4.5f + st * .6f, 4.5f + st * .6f, P)
        }
    } else if (st >= 1 && mood != Mood.SAD) {
        e(44f, 78f, 5.5f, 4.5f, P); val x = 60 + bw; e(x - 4, 84f, 6.5f, 9f, B); b(x - 15, 93f, 24f, 3.4f, 1.7f, 0xFF7B8794); b(x - 18, 87.5f, 6f, 14f, 2f, 0xFF4A5563); b(x + 6, 87.5f, 6f, 14f, 2f, 0xFF4A5563); e(x - 3, 94.5f, 4.2f, 4.2f, P)
    } else { e(49f, 77f, 5.5f, 4.5f, P); e(71f, 77f, 5.5f, 4.5f, P) }
    for (x in listOf(35f, 85f)) { e(x, 24f, 10f, 10f, B); e(x, 24f, 5.8f, 5.8f, 0xFFF4A6A6) }
    e(60f, 47f, 33f, 28f, B); e(60f, 57f, 23f, 16f, C); p("M54 22 q6 -6 12 0", D, 2f, .55f)
    if (st >= 2 && out !in listOf("cap", "santa", "witch")) { p("M28 35 q32 -12 64 0", 0xFFEF4F5F, 6.5f); p("M91 35 l9 -4 l-2 8 z M91 35 l8 6 l-8 1 z", 0xFFEF4F5F); p("M48 30.5 h24", 0xFFFFFFFF, 1.4f, .6f) }
    when (mood) {
        Mood.SLEEPY -> p("M41 47 q6 4 12 0 M67 47 q6 4 12 0", K, 2.4f)
        Mood.CHEER -> p("M41 48 q6 -7 12 0 M67 48 q6 -7 12 0", K, 2.6f)
        else -> { for (x in listOf(47f, 73f)) { e(x, 46f, 6f, 6f, K); e(x + 2.2f, 43.6f, 2.2f, 2.2f, 0xFFFFFFFF); e(x - 2, 48.5f, 1f, 1f, 0xFFFFFFFF) }; if (mood == Mood.SAD) p("M39 37 l11 3 M81 37 l-11 3", K, 2f) }
    }
    if (out == "sun") { p("M36 42 h48", 0xFF111111, 2.4f); b(37f, 40f, 19f, 12f, 5f, 0xFF111111); b(64f, 40f, 19f, 12f, 5f, 0xFF111111); p("M41 43 l5 0", 0xFFFFFFFF, 1.6f, a = .7f); p("M68 43 l5 0", 0xFFFFFFFF, 1.6f, a = .7f) }
    e(37f, 58f, 6.5f, 3.8f, 0xFFF59A9A, .6f); e(83f, 58f, 6.5f, 3.8f, 0xFFF59A9A, .6f); e(60f, 53.5f, 3.2f, 2.3f, 0xFFE57B8A)
    when (mood) {
        Mood.SAD -> p("M54 62 q6 -4.5 12 0", K, 1.8f)
        Mood.SLEEPY -> e(60f, 60f, 2.6f, 2f, K)
        Mood.CHEER -> { p("M52 57.5 q8 10 16 0 z", K); p("M55 61 q5 3 10 0", 0xFFE57B8A) }
        else -> { b(57.6f, 58.2f, 4.8f, 4.2f, 1f, 0xFFFFFFFF); p("M53.5 57 q3.25 3.6 6.5 0 q3.25 3.6 6.5 0", K, 1.8f) }
    }
    if (st >= 3) p("M46 79 q7 4.5 14 0 M60 79 q7 4.5 14 0", D, 1.6f)
    if (st >= 4) { p("M41 71 q19 14 38 0", 0xFFF5C542, 2.8f); e(60f, 79f, 4.6f, 4.6f, 0xFFF5C542) }
    when (out) {
        "bow" -> { withTransform({ translate(84f, 14f); rotate(18f, androidx.compose.ui.geometry.Offset.Zero) }) { p("M0 0 l-11 -7 v14z M0 0 l11 -7 v14z", 0xFFFF6B9A); e(0f, 0f, 3.4f, 3.4f, 0xFFE04A7C) } }
        "cap" -> { p("M29 32 Q31 8 60 8 Q89 8 91 32 Z", 0xFF3F7EE8); p("M60 8 v24", 0xFF2C5FB8, 1.5f); e(60f, 9f, 2.6f, 2.6f, 0xFF2C5FB8); p("M86 30 Q104 28 110 34 Q96 38 84 35 Z", 0xFF2C5FB8) }
        "party" -> { p("M48 23 L60 -6 L72 23 Z", 0xFFB07CFF); p("M52 14 l4 0 M60 5 l3 0 M63 17 l4 0", 0xFFFFE27A, 2.6f); e(60f, -6f, 4f, 4f, 0xFFFFE27A); p("M47 23 h26", 0xFFFF6B9A, 3.4f) }
        "santa" -> { p("M30 30 Q40 2 70 4 Q92 6 100 26 L92 26 Q84 14 72 14 Q50 14 30 30Z", 0xFFD8344A); p("M27 31 Q60 15 92 28", 0xFFFFFFFF, 7f); e(99f, 28f, 5.5f, 5.5f, 0xFFFFFFFF) }
        "witch" -> { p("M22 30 Q60 18 98 30 Q60 36 22 30Z", 0xFF2A2140); p("M42 27 L58 -6 L66 -2 L78 27 Z", 0xFF2A2140); p("M44 24 Q60 20 77 24", 0xFFFF9A3C, 3.2f) }
        "crown" -> { p("M40 22 L42 4 L51 14 L60 1 L69 14 L78 4 L80 22 Z", 0xFFF5C542); p("M40 22 L42 4 L51 14 L60 1 L69 14 L78 4 L80 22 Z", 0xFFC9961C, 1.4f); e(60f, 15f, 2.6f, 2.6f, 0xFFEF4F5F); e(48f, 18f, 1.8f, 1.8f, 0xFF5EA8FF); e(72f, 18f, 1.8f, 1.8f, 0xFF5EA8FF) }
    }
    if (st >= 4 || h.streak >= 7 || h.fur == "golden") p("M98 30 l2 -5 l2 5 l5 2 l-5 2 l-2 5 l-2 -5 l-5 -2z", 0xFFFFE27A)
}
