package de.toniammersee.notes.ink

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import de.toniammersee.notes.core.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Geodreieck in Weltkoordinaten. Lokal: Mitte der langen Seite = (0,0), lange Seite waagerecht, Spitze bei (0,-L/2).
 * Maßstab: 1000 Einheiten = 21 cm.
 */
class Ruler {
    enum class Hit { NONE, MOVE, TURN, EDGE }
    var visible = false
    var x = 500f; var y = 700f; var angle = 0f
    var edgeA = Pt(0f, 0f); var edgeB = Pt(0f, 0f)
    private val half = 380f; private val mm = PAGE_W / 210f

    private fun world(l: Pt) = Pt(x + l.x * cos(angle) - l.y * sin(angle), y + l.x * sin(angle) + l.y * cos(angle))
    private fun local(px: Float, py: Float): Pt { val dx = px - x; val dy = py - y; return Pt(dx * cos(angle) + dy * sin(angle), -dx * sin(angle) + dy * cos(angle)) }

    fun hit(px: Float, py: Float, scale: Float): Hit {
        if (!visible) return Hit.NONE
        val l = local(px, py)
        if ((l - Pt(0f, -half - 60)).len() <= max(44f, 36 / scale)) return Hit.TURN
        val c = listOf(Pt(-half, 0f), Pt(half, 0f), Pt(0f, -half))
        val (i, d) = (0..2).map { it to segDist(l.x, l.y, c[it].x, c[it].y, c[(it + 1) % 3].x, c[(it + 1) % 3].y) }.minBy { it.second }
        if (d <= max(20f, 16 / scale)) { edgeA = world(c[i]); edgeB = world(c[(i + 1) % 3]); return Hit.EDGE }
        return if (l.y <= 0 && l.y >= -(half - abs(l.x))) Hit.MOVE else Hit.NONE
    }
    /** Dreht zum Finger hin und rastet alle 15° ein. */
    fun turnTo(px: Float, py: Float) { var a = atan2(py - y, px - x) + (PI / 2).toFloat(); val s = (PI / 12).toFloat(); val r = Math.round(a / s) * s; if (abs(a - r) < .045f) a = r; angle = a }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x338DB4FF }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.6f }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = 15f; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    private val grip = Paint(Paint.ANTI_ALIAS_FLAG)

    fun draw(c: Canvas, dark: Boolean) {
        if (!visible) return
        val col = if (dark) 0xFFC9D8F5.toInt() else 0xFF2B3A55.toInt(); ink.color = col; txt.color = col
        c.save(); c.translate(x, y); c.rotate(angle * 180 / PI.toFloat())
        val tri = Path().apply { moveTo(-half, 0f); lineTo(half, 0f); lineTo(0f, -half); close() }
        c.drawPath(tri, fill); c.drawPath(tri, ink)
        // Lineal: Null in der Mitte wie beim echten Geodreieck
        for (i in -79..79) { val px = i * mm; val len = if (i % 10 == 0) 15f else if (i % 5 == 0) 10f else 6f; if (len < half - abs(px)) c.drawLine(px, 0f, px, -len, ink); if (i % 10 == 0 && abs(i) <= 70) c.drawText("${abs(i / 10)}", px, -20f, txt) }
        val r = 235f
        c.drawArc(-r, -r, r, r, 180f, 180f, false, ink)
        for (g in 0..180 step 5) { val a = g * PI / 180; val k = if (g % 10 == 0) 13f else 7f; c.drawLine((r * cos(a)).toFloat(), (-r * sin(a)).toFloat(), ((r - k) * cos(a)).toFloat(), (-(r - k) * sin(a)).toFloat(), ink); if (g % 30 == 0) c.drawText("$g", ((r - 28) * cos(a)).toFloat(), (-(r - 28) * sin(a)).toFloat() + if (g % 180 == 0) -40f else 5f, txt) }
        c.drawLine(0f, 0f, 0f, -half, ink)
        c.drawLine(0f, -half, 0f, -half - 60, ink)
        grip.color = 0xFFB7A1F7.toInt(); c.drawCircle(0f, -half - 60, 20f, grip); grip.color = 0xFF1B1233.toInt(); c.drawCircle(0f, -half - 60, 7f, grip)
        c.restore()
    }
}
