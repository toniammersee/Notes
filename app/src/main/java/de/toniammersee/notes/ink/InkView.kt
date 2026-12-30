package de.toniammersee.notes.ink

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.input.motionprediction.MotionEventPredictor
import de.toniammersee.notes.core.*
import de.toniammersee.notes.data.Audio
import de.toniammersee.notes.data.Prefs
import de.toniammersee.notes.data.Tool
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Schreibfläche: alle Seiten untereinander, frei verschiebbar und zoombar.
 *
 * Damit das Schreiben flüssig bleibt, liegt jede sichtbare Seite als fertiges Bild vor. Ein Hintergrundthread hält es aktuell
 * und zeichnet nur geänderte Bereiche neu. Frisch geschriebene Striche liegen bis dahin als Vektoren darüber.
 * Beim Hineinzoomen kommt ein scharfes Bild des sichtbaren Ausschnitts dazu.
 */
@SuppressLint("ViewConstructor")
class InkView(ctx: Context, val st: EditorState, private val prefs: Prefs) : View(ctx) {
    var cur by mutableIntStateOf(0); private set
    var zoom by mutableFloatStateOf(1f); private set
    val ruler = Ruler()
    var rulerOn by mutableStateOf(false); private set
    /** Während der Stift schreibt, blenden sich schwebende Leisten aus. */
    var writing by mutableStateOf(false); private set
    var dark = false; set(v) { if (field != v) { field = v; layers.clear(); sharp = null; refresh() } }

    var onTouch: () -> Unit = {}
    /** Antippen mit dem Textwerkzeug: vorhandener Text oder null für einen neuen */
    var onText: (page: String, x: Float, y: Float, t: TextBox?) -> Unit = { _, _, _, _ -> }
    var onAddPage: () -> Unit = {}
    var onRecordingAt: (Long) -> Unit = {}

    // Ansicht: Bildschirm = Welt * s + t
    private var s = 0f; private var tx = 0f; private var ty = 0f
    private var fit = 1f
    private var tops = FloatArray(0); private var total = 0f
    private val dp = resources.displayMetrics.density
    private val ui = Handler(Looper.getMainLooper())

    // ---------------------------------------------------------------- Seitenlage
    private fun layoutPages() {
        val p = st.pages; tops = FloatArray(p.size); var y = GAP
        p.forEachIndexed { i, x -> tops[i] = y; y += x.h + GAP }; total = y + ADD_H
    }
    private fun pageAt(wy: Float): Int { for (i in tops.indices.reversed()) if (wy >= tops[i] - GAP / 2) return i; return 0 }
    private fun wx(x: Float) = (x - tx) / s
    private fun wy(y: Float) = (y - ty) / s

    fun goTo(i: Int, animate: Boolean = false) {
        if (i !in st.pages.indices) return
        if (s == 0f) { pending = i; return }
        fling = null; ty = -(tops[i] - GAP / 2) * s; clamp(); moved(); if (!animate) settle()
    }
    private var pending = 0
    fun toggleRuler() { ruler.visible = !ruler.visible; rulerOn = ruler.visible; if (ruler.visible) { ruler.x = PAGE_W / 2; ruler.y = wy(height / 2f) + 215; ruler.angle = 0f }; invalidate() }
    fun fitWidth() { val c = wy(height / 2f); s = fit; tx = 0f; ty = height / 2f - c * s; clamp(); moved(); settle() }
    /** Sichtbare Mitte in Seitenkoordinaten, für Eingefügtes */
    fun center(): Pt { val i = cur.coerceIn(st.pages.indices); return Pt(wx(width / 2f).coerceIn(150f, PAGE_W - 150), (wy(height / 2f) - tops[i]).coerceIn(150f, st.pages[i].h - 150)) }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        if (w == 0 || h == 0) return
        val first = s == 0f; val old = fit; fit = w / PAGE_W; layoutPages()
        if (first) { s = fit; tx = 0f; goTo(pending) } else { val c = (oh / 2f - ty) / s; s = s / old * fit; tx = tx / max(1, ow) * w; ty = h / 2f - c * s }
        if (cacheW != cacheWidth()) { cacheW = cacheWidth(); layers.clear() }
        clamp(); moved(); settle()
    }
    private fun clamp() {
        s = s.coerceIn(fit * .5f, fit * 10f); val pw = PAGE_W * s
        tx = if (pw <= width) (width - pw) / 2 else tx.coerceIn(width - pw, 0f)
        ty = if (total * s <= height) 0f else ty.coerceIn(height - total * s, 0f)
    }
    private fun moved() { val n = pageAt(wy(height * .4f)); if (n != cur) cur = n; if (abs(zoom - s / fit) > .005f) zoom = s / fit; requestCaches(); invalidate(); ui.removeCallbacks(settler); ui.postDelayed(settler, 160) }
    private val settler = Runnable { settle() }

    // ---------------------------------------------------------------- Zwischenbilder
    private class Layer(val bmp: Bitmap, val page: Page)
    /** Scharfes Bild des Ausschnitts: Welt-Ursprung [ox],[oy], Maßstab [s]; [pages] = gezeichneter Stand je Seite */
    private class Sharp(val bmp: Bitmap, val ox: Float, val oy: Float, val s: Float, val pages: Map<String, Page>, val tops: Map<String, Float>)
    private val layers = LinkedHashMap<String, Layer>()
    private val busy = HashSet<String>()
    private var sharp: Sharp? = null
    private var sharpBusy = false
    private var settled = false
    private var cacheW = 0
    private fun cacheWidth() = ((width + 255) / 256 * 256).coerceIn(512, 1792)
    private val thread = HandlerThread("ink", android.os.Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val bg = Handler(thread.looper)
    private val renderer = PageRenderer(st.repo.files)
    private val painter = InkPainter()
    private var lastStroke = 0L
    private var gone = false

    private fun visible(extra: Float = 0f): IntRange {
        if (s == 0f || tops.isEmpty()) return IntRange.EMPTY
        val t = wy(-extra); val b = wy(height + extra); var a = -1; var z = -2
        for (i in tops.indices) { if (i >= st.pages.size) break; if (tops[i] <= b && tops[i] + st.pages[i].h >= t) { if (a < 0) a = i; z = i } }
        return if (a < 0) IntRange.EMPTY else a..z
    }

    /** Neu dazugekommene Striche, wenn sich sonst nichts geändert hat; null = Bild muss neu gezeichnet werden. */
    private fun extras(old: Page, new: Page): List<Stroke>? {
        if (old === new) return emptyList()
        if (old.h != new.h || old.paper != new.paper || old.pdf != new.pdf || old.texts !== new.texts && old.texts != new.texts || old.images !== new.images && old.images != new.images) return null
        val a = old.strokes; val b = new.strokes; if (b.size < a.size) return null
        if (a !== b) for (i in a.indices) if (a[i] !== b[i]) return null
        return b.subList(a.size, b.size)
    }
    private fun canWait(x: List<Stroke>?) = x != null && (x.isEmpty() || x.size <= 24 && (writing || System.currentTimeMillis() - lastStroke < 500))

    private fun requestCaches() {
        if (gone || cacheW == 0) return
        val vis = visible(height * .5f); val ids = HashSet<String>()
        for (i in vis) { val p = st.pages[i]; ids += p.id; val l = layers[p.id]
            if (l == null || l.page !== p && !canWait(extras(l.page, p))) render(p, l) }
        if (layers.size > ids.size + 2) { val it = layers.keys.iterator(); while (it.hasNext() && layers.size > ids.size + 2) if (it.next() !in ids) it.remove() }
        val sh = sharp; if (sh != null && settled && !sharpBusy) for (i in visible()) { val p = st.pages[i]; val o = sh.pages[p.id] ?: continue; if (o !== p && !canWait(extras(o, p))) { renderSharp(sh); break } }
    }
    private fun render(p: Page, old: Layer?) {
        if (!busy.add(p.id)) return
        val w = cacheW; val d = dark
        bg.post {
            val k = w / PAGE_W
            val b = runCatching {
                val dirt = old?.takeIf { it.bmp.width == w }?.let { renderer.dirty(it.page, p) }
                if (dirt == null) renderer.bitmap(p, d, w)
                else if (dirt === PageRenderer.NONE) old.bmp
                else old.bmp.copy(Bitmap.Config.ARGB_8888, true).also { n -> val c = Canvas(n); c.scale(k, k); renderer.draw(c, p, d, k, snap(dirt, 0f, 0f, k)) }
            }.getOrNull()
            ui.post { busy -= p.id; if (gone) return@post; if (b != null && d == dark && w == cacheW) { layers.remove(p.id); layers[p.id] = Layer(b, p) }; requestCaches(); invalidate() }
        }
    }
    /** Auf ganze Pixel gerundet, sonst entstehen beim Teilzeichnen Nähte. */
    private fun snap(b: Box, ox: Float, oy: Float, k: Float) = Box(kotlin.math.floor((b.l - ox) * k) / k + ox, kotlin.math.floor((b.t - oy) * k) / k + oy, kotlin.math.ceil((b.r - ox) * k) / k + ox, kotlin.math.ceil((b.b - oy) * k) / k + oy)

    private fun settle() {
        settled = true; ui.removeCallbacks(settler)
        if (s == 0f || width == 0) return
        if (s > cacheW / PAGE_W * 1.08f) { val x = sharp; if (x == null || x.s != s || abs(x.ox - wx(0f)) > .01f || abs(x.oy - wy(0f)) > .01f) renderSharp(null) } else sharp = null
        requestCaches()
    }
    private fun renderSharp(old: Sharp?) {
        if (sharpBusy) return
        sharpBusy = true
        val k = s; val ox = wx(0f); val oy = wy(0f); val w = width; val h = height; val d = dark
        val l = visible().map { st.pages[it] to tops[it] }; val same = old != null && old.s == k && old.ox == ox && old.oy == oy && old.bmp.width == w && old.bmp.height == h
        bg.post {
            val r = runCatching {
                val b = if (same) old!!.bmp.copy(Bitmap.Config.ARGB_8888, true) else Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = Canvas(b); c.scale(k, k); c.translate(-ox, -oy)
                l.forEach { (p, top) ->
                    val view = Box(max(0f, ox), max(0f, oy - top), min(PAGE_W, ox + w / k), min(p.h, oy - top + h / k)); if (view.w <= 0 || view.h <= 0) return@forEach
                    val o = if (same) old!!.pages[p.id] else null; if (o === p) return@forEach
                    val dirt = o?.let { renderer.dirty(it, p) }; if (dirt === PageRenderer.NONE) return@forEach
                    c.save(); c.translate(0f, top); renderer.draw(c, p, d, k, if (dirt == null) view else snap(dirt, ox, oy - top, k), view = view); c.restore()
                }
                Sharp(b, ox, oy, k, l.associate { it.first.id to it.first }, l.associate { it.first.id to it.second })
            }.getOrNull()
            ui.post { sharpBusy = false; if (gone) return@post; if (r != null && d == dark) sharp = r; if (settled && (s != k || wx(0f) != ox || wy(0f) != oy)) settle() else requestCaches(); invalidate() }
        }
    }
    /** Nach jeder Änderung am Heft */
    fun refresh() { layoutPages(); if (s != 0f) { clamp(); moved(); if (st.pages.size <= cur) cur = st.pages.size - 1 }; checkIdle(); invalidate() }
    private val idle = Runnable { requestCaches() }
    private fun checkIdle() { ui.removeCallbacks(idle); ui.postDelayed(idle, 560) }
    fun release() { gone = true; ui.removeCallbacksAndMessages(null); bg.removeCallbacksAndMessages(null); thread.quitSafely(); layers.clear(); sharp = null }

    // ---------------------------------------------------------------- Zeichnen
    private val pageP = Paint(); private val bmpP = Paint(Paint.FILTER_BITMAP_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val fillP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = resources.getFont(de.toniammersee.notes.R.font.inter_500) }
    var desk = 0xFF08070F.toInt(); var muted = 0xFF9C99B3.toInt()
    private val accent = 0xFF8E6BF0.toInt()

    override fun onDraw(c: Canvas) {
        // Compose schneidet eingebettete Ansichten nicht zu
        c.save(); c.clipRect(0, 0, width, height); c.drawColor(desk); if (s != 0f) paint(c); c.restore()
    }
    private fun paint(c: Canvas) {
        val vis = visible(); val drag = move
        c.save(); c.translate(tx, ty); c.scale(s, s)
        for (i in vis) {
            val p = st.pages[i]; c.save(); c.translate(0f, tops[i])
            pageP.color = if (dark && p.pdf == null) PAPER_DARK else -1; c.drawRect(0f, 0f, PAGE_W, p.h, pageP)
            c.clipRect(0f, 0f, PAGE_W, p.h)
            layers[p.id]?.let { l -> c.drawBitmap(l.bmp, null, RectF(0f, 0f, PAGE_W, p.h), bmpP); extras(l.page, p)?.forEach { painter.draw(c, it, dark && p.pdf == null) } }
            c.restore()
        }
        sharp?.let { x ->
            if (settled && x.s == s || layers.isEmpty() || x.s / s in .5f..4f) {
                val w = x.bmp.width / x.s; val h = x.bmp.height / x.s
                c.save(); c.clipRect(x.ox, x.oy, x.ox + w, x.oy + h)
                for (i in vis) { val p = st.pages[i]; val o = x.pages[p.id] ?: continue; if (x.tops[p.id] != tops[i]) continue
                    c.save(); c.clipRect(0f, tops[i], PAGE_W, tops[i] + p.h); c.drawBitmap(x.bmp, null, RectF(x.ox, x.oy, x.ox + w, x.oy + h), if (x.s == s) null else bmpP)
                    c.translate(0f, tops[i]); extras(o, p)?.forEach { painter.draw(c, it, dark && p.pdf == null) }; c.restore() }
                c.restore()
            }
        }
        // Aufnahme: was gerade geschrieben wurde, leuchtet auf
        Audio.playing?.let { t -> val now = t.start + Audio.pos; for (i in vis) { val p = st.pages[i]; c.save(); c.translate(0f, tops[i]); p.strokes.forEach { x -> if (x.time in now - 4000..now) { line.color = accent; line.alpha = 110; line.strokeWidth = x.width + 10; c.drawPath(x.xy.inkPath(), line) } }; c.restore() }; postInvalidateDelayed(100) }
        live?.let { drawLive(c, it) }
        lasso?.let { l -> line.color = accent; line.alpha = 255; line.strokeWidth = 2f / s * dp; line.pathEffect = DashPathEffect(floatArrayOf(6 * dp / s, 5 * dp / s), 0f); c.drawPath(l.toArray().inkPath(), line); line.pathEffect = null }
        st.sel?.let { x -> val i = st.index(x.page); if (i >= 0) { c.save(); c.translate(0f, tops[i]); drawSel(c, x, drag, dark && st.pages[i].pdf == null); c.restore() } }
        ruler.draw(c, dark)
        if (eraserAt != null) { line.color = 0xFF888888.toInt(); line.alpha = 220; line.strokeWidth = 1.5f * dp / s; c.drawCircle(eraserAt!!.x, eraserAt!!.y, eraserR(), line) }
        drawLaser(c)
        // Knopf unter der letzten Seite
        if (tops.isNotEmpty()) { val y = total - ADD_H - GAP / 2; if (wy(height.toFloat()) > y) { line.color = muted; line.alpha = 150; line.strokeWidth = 2f; line.pathEffect = DashPathEffect(floatArrayOf(14f, 12f), 0f); c.drawRoundRect(0f, y, PAGE_W, y + ADD_H - 20, 18f, 18f, line); line.pathEffect = null; label.color = muted; label.textSize = 15 * dp / fit; c.drawText("Neue Seite", PAGE_W / 2, y + (ADD_H - 20) / 2 + label.textSize * .35f, label) } }
        c.restore()
        // Wo bin ich? Schmaler Rollbalken
        if (total * s > height * 1.02f) { val hh = max(36 * dp, height * height / (total * s)); val y = -ty / (total * s - height) * (height - hh); fillP.color = muted; fillP.alpha = 90; c.drawRoundRect(width - 5 * dp, y + 3 * dp, width - 2 * dp, y + hh - 3 * dp, 2 * dp, 2 * dp, fillP) }
    }

    // ---------------------------------------------------------------- Auswahl zeichnen und anfassen
    private class Move(val kind: Int, val x: Float, val y: Float, val box: Box) { var f = Xf(box.cx, box.cy) }
    private var move: Move? = null
    private fun knob() = 9 * dp / s
    private fun turnAt(b: Box) = Pt(b.cx, b.t - 34 * dp / s)
    private fun drawSel(c: Canvas, x: Sel, m: Move?, d: Boolean) {
        if (m != null) {
            c.save(); val f = m.f; c.translate(f.px + f.tx, f.py + f.ty); c.rotate(f.degrees); c.scale(f.scale, f.scale); c.translate(-f.px, -f.py)
            x.images.forEach { renderer.drawImage(c, it) }; x.strokes.forEach { painter.draw(c, it, d) }; x.texts.forEach { TextRender.draw(c, it, d) }
            drawFrame(c, x.box); c.restore()
        } else drawFrame(c, x.box)
    }
    private fun drawFrame(c: Canvas, bb: Box) {
        val b = bb.grow(6 * dp / s); line.color = accent; line.alpha = 255; line.strokeWidth = 1.6f * dp / s
        c.drawRoundRect(b.l, b.t, b.r, b.b, 4 * dp / s, 4 * dp / s, line); val t = turnAt(b); c.drawLine(b.cx, b.t, t.x, t.y, line)
        listOf(Pt(b.r, b.b), Pt(b.l, b.b), Pt(b.r, b.t), Pt(b.l, b.t), t).forEach { fillP.color = -1; c.drawCircle(it.x, it.y, knob() * .8f, fillP); c.drawCircle(it.x, it.y, knob() * .8f, line) }
    }
    /** 0 = nichts, 1 = verschieben, 2 = Größe, 3 = drehen */
    private fun selHit(x: Float, y: Float): Move? {
        val q = st.sel ?: return null; val i = st.index(q.page); if (i < 0) return null; val b = q.box.grow(6 * dp / s); val py = y - tops[i]; val r = 22 * dp / s
        val t = turnAt(b)
        if (hypot(x - t.x, py - t.y) < r) return Move(3, x, py, q.box)
        if (listOf(b.l to b.t, b.r to b.t, b.l to b.b, b.r to b.b).any { hypot(x - it.first, py - it.second) < r * .8f }) return Move(2, x, py, q.box)
        return if (b.has(x, py)) Move(1, x, py, q.box) else null
    }
    private fun startMove(m: Move) { val q = st.sel ?: return; move = m; st.live(q.page) { st.without(it, q) } }
    private fun dragSel(x: Float, y: Float) {
        val m = move ?: return; val q = st.sel ?: return; val py = y - tops[st.index(q.page)]
        m.f = when (m.kind) {
            1 -> Xf(m.box.cx, m.box.cy, x - m.x, py - m.y)
            2 -> Xf(m.box.cx, m.box.cy, scale = (hypot(x - m.box.cx, py - m.box.cy) / max(1f, hypot(m.x - m.box.cx, m.y - m.box.cy))).coerceIn(.1f, 10f))
            else -> { var a = atan2(py - m.box.cy, x - m.box.cx) - atan2(m.y - m.box.cy, m.x - m.box.cx); val st15 = (PI / 12).toFloat(); val r = Math.round(a / st15) * st15; if (abs(a - r) < .05f) a = r; Xf(m.box.cx, m.box.cy, angle = a) }
        }
        invalidate()
    }
    private fun dropSel() {
        val m = move ?: return; move = null; val q = st.sel ?: return st.cancelLive(); val from = st.index(q.page)
        if (m.f.identity) { st.cancelLive(); return }
        // Über den Seitenrand gezogen: auf die Seite legen, über der die Mitte liegt
        val to = pageAt(tops[from] + m.box.cy + m.f.ty); val f = m.f.copy(ty = m.f.ty + tops[from] - tops[to])
        val n = q.moved(f, st.pages[to].id)
        st.live(n.page) { st.with(it, n) }; st.endLive(); st.sel = n
    }

    // ---------------------------------------------------------------- Stift
    private class Live(val page: Int, val top: Float, val tool: Tool, val kind: PenKind, val color: Int, val width: Float, val dash: Int) {
        val xy = FloatList(512); val pr = FloatList(256); var shape: FloatArray? = null; var start = System.currentTimeMillis(); var q = -1f; var edge: Pair<Pt, Pt>? = null; var ax = 0f; var ay = 0f
        fun stroke() = Stroke(shape ?: xy.toArray(), color, width, kind, if (shape == null && kind == PenKind.FOUNTAIN && dash == 0) pr.toArray() else null, dash, start)
    }
    private var live: Live? = null
    private var tail: FloatArray? = null
    private var lasso: FloatList? = null
    private var eraserAt: Pt? = null
    private var erasing = false
    private var erasePage = 0
    private var ex = 0f; private var ey = 0f
    private var downX = 0f; private var downY = 0f
    private var stillX = 0f; private var stillY = 0f
    private val predictor by lazy { runCatching { MotionEventPredictor.newInstance(this) }.getOrNull() }
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop.toFloat()

    private fun drawLive(c: Canvas, l: Live) {
        c.save(); c.translate(0f, l.top); c.clipRect(0f, 0f, PAGE_W, st.pages.getOrNull(l.page)?.h ?: PAGE_H)
        val d = dark && st.pages.getOrNull(l.page)?.pdf == null; val t = tail
        if (l.shape == null && t != null && l.xy.size >= 2) {
            // Vorhergesagte Spitze verkürzt die gefühlte Verzögerung; sie wird nie gespeichert
            val xy = l.xy.toArray() + t; val pr = l.pr.toArray(); painter.draw(c, Stroke(xy, l.color, l.width, l.kind, if (l.kind == PenKind.FOUNTAIN && l.dash == 0) pr + FloatArray(t.size / 2) { pr.last() } else null, l.dash), d)
        } else if (l.shape != null || l.xy.size > 0) painter.draw(c, l.stroke(), d)
        c.restore()
    }
    private fun eraserR() = prefs.eraser * dp / s

    private fun penDown(e: MotionEvent, erase: Boolean) {
        val x = wx(e.x); val y = wy(e.y); val i = pageAt(y); downX = e.x; downY = e.y; if (i !in st.pages.indices || y > total - ADD_H - GAP / 2) return
        writing = true; st.sel?.let { if (!erase) selHit(x, y)?.let { m -> startMove(m); return } }
        val tool = enumOr(prefs.tool, Tool.PEN)
        if (erase || tool == Tool.ERASER) { st.sel = null; erasing = true; erasePage = i; ex = x; ey = y; eraseTo(x, y); return }
        when (tool) {
            Tool.LASER -> { laser.add(Trail().apply { add(x, y) }); invalidate() }
            Tool.LASSO -> { st.sel = null; lasso = FloatList().apply { add(x); add(y) } }
            Tool.TEXT, Tool.HAND -> st.sel = null
            else -> {
                st.sel = null; val p = prefs.pen
                live = Live(i, tops[i], tool, p.kind, p.color, p.width, p.dash).also { l ->
                    l.ax = x; l.ay = y - tops[i]
                    if (tool != Tool.SHAPE && ruler.hit(x, y, s) == Ruler.Hit.EDGE) l.edge = Pt(ruler.edgeA.x, ruler.edgeA.y - tops[i]) to Pt(ruler.edgeB.x, ruler.edgeB.y - tops[i])
                    if (tool == Tool.SHAPE) l.shape = floatArrayOf(l.ax, l.ay) else add(l, e.x, e.y, press(e, -1))
                }
                stillX = e.x; stillY = e.y; if (tool != Tool.SHAPE && prefs.holdShape) ui.postDelayed(hold, HOLD)
            }
        }
        invalidate()
    }
    private fun press(e: MotionEvent, h: Int): Float { val t = e.getToolType(0); return if (t == MotionEvent.TOOL_TYPE_STYLUS || t == MotionEvent.TOOL_TYPE_ERASER) (if (h < 0) e.pressure else e.getHistoricalPressure(h)).coerceIn(.05f, 1f) else .5f }
    private fun add(l: Live, sx: Float, sy: Float, p: Float) {
        var a = Pt(wx(sx), wy(sy) - l.top); l.edge?.let { a = project(a, it.first, it.second) }
        val n = l.xy.size; if (n >= 2 && hypot(a.x - l.xy[n - 2], a.y - l.xy[n - 1]) < 1f) return
        l.q = if (l.q < 0) p else l.q * .6f + p * .4f
        l.xy.add(a.x); l.xy.add(a.y); l.pr.add(l.q)
    }
    private fun penMove(e: MotionEvent) {
        if (move != null) return dragSel(wx(e.x), wy(e.y))
        if (erasing) { for (h in 0 until e.historySize) eraseTo(wx(e.getHistoricalX(h)), wy(e.getHistoricalY(h))); eraseTo(wx(e.x), wy(e.y)); return }
        lasso?.let { l -> for (h in 0 until e.historySize) { l.add(wx(e.getHistoricalX(h))); l.add(wy(e.getHistoricalY(h))) }; l.add(wx(e.x)); l.add(wy(e.y)); invalidate(); return }
        val l = live
        if (l == null) { if (prefs.tool == Tool.LASER.name) laser.lastOrNull()?.let { t -> for (h in 0 until e.historySize) t.add(wx(e.getHistoricalX(h)), wy(e.getHistoricalY(h))); t.add(wx(e.x), wy(e.y)); invalidate() }; return }
        if (l.tool == Tool.SHAPE) { var x = wx(e.x); var y = wy(e.y) - l.top; val k = enumOr(prefs.shape, Shape.LINE)
            if (k == Shape.LINE || k == Shape.ARROW) { val a = abs(atan2(y - l.ay, x - l.ax)) * 180 / PI.toFloat(); if (a < 2.5f || a > 177.5f) y = l.ay else if (abs(a - 90) < 2.5f) x = l.ax }
            l.shape = shapeXY(k, l.ax, l.ay, x, y); invalidate(); return }
        if (l.shape != null) return
        for (h in 0 until e.historySize) add(l, e.getHistoricalX(h), e.getHistoricalY(h), press(e, h))
        add(l, e.x, e.y, press(e, -1))
        tail = if (l.edge != null) null else runCatching { predictor?.predict()?.let { p -> if (p.pointerCount > 0) floatArrayOf(wx(p.x), wy(p.y) - l.top).also { _ -> p.recycle() } else null } }.getOrNull()
        if (hypot(e.x - stillX, e.y - stillY) > 5 * dp) { stillX = e.x; stillY = e.y; ui.removeCallbacks(hold); if (prefs.holdShape) ui.postDelayed(hold, HOLD) }
        invalidate()
    }
    /** Stift am Ende still gehalten: aus der Skizze wird eine saubere Form. */
    private val hold = Runnable { live?.let { l -> if (l.shape == null) recognize(l.xy.toArray())?.let { l.shape = it; tail = null; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); invalidate() } } }

    private fun penUp(e: MotionEvent, cancel: Boolean) {
        ui.removeCallbacks(hold); tail = null; writing = false; lastStroke = System.currentTimeMillis(); val tap = hypot(e.x - downX, e.y - downY) < slop
        if (move != null) { if (cancel) { move = null; st.cancelLive() } else dropSel(); refresh(); return }
        if (erasing) { erasing = false; eraserAt = null; st.endLive(); checkIdle(); invalidate(); return }
        val l = live; live = null; val q = lasso; lasso = null
        if (cancel) { invalidate(); return }
        if (q != null) {
            // Ein geschlossener Kreis endet, wo er anfing. Ein Tipp ist es nur, wenn der Stift nie weit weg war.
            val a = q.toArray(); select(a, a.indices.step(2).all { hypot(a[it] - a[0], a[it + 1] - a[1]) * s < slop }); invalidate(); return
        }
        if (l != null) {
            val x = l.stroke().let { if (l.shape == null) thin(it) else it }
            if (x.n > 1 || l.tool != Tool.SHAPE) st.pages.getOrNull(l.page)?.let { p -> st.edit(p.id) { it.copy(strokes = it.strokes + x) } }
        } else if (tap) tapAt(wx(e.x), wy(e.y))
        checkIdle(); invalidate()
    }
    private fun eraseTo(x: Float, y: Float) {
        val r = eraserR(); eraserAt = Pt(x, y); val i = erasePage; val p = st.pages.getOrNull(i) ?: return
        // Zwischen zwei Messpunkten auffüllen, sonst springt der Radierer bei schnellen Bewegungen
        val n = max(1, (hypot(x - ex, y - ey) / (r * .7f)).toInt()); val fine = prefs.eraserFine; var l = p.strokes; var ch = false
        for (k in 1..n) { val a = ex + (x - ex) * k / n; val b = ey + (y - ey) * k / n - tops[i]
            if (l.none { it.hit(a, b, r) }) continue
            l = if (fine) l.flatMap { it.cut(a, b, r) } else l.filter { !it.hit(a, b, r) }; ch = true }
        ex = x; ey = y; if (ch) st.live(p.id) { it.copy(strokes = l) }; invalidate()
    }
    private fun select(q: FloatArray, tap: Boolean) {
        val i = pageAt(q[1]); val p = st.pages.getOrNull(i) ?: return; val t = tops[i]
        if (tap || q.size < 8) { st.sel = pick(p, q[0], q[1] - t); return }
        val g = FloatArray(q.size) { if (it % 2 == 0) q[it] else q[it] - t }
        val n = Sel(p.id, p.strokes.filter { x -> var c = 0; for (k in 0 until x.n) if (inPolygon(x.xy[2 * k], x.xy[2 * k + 1], g)) c++; c > x.n * .6f },
            p.texts.filter { val b = TextRender.box(it); inPolygon(b.cx, b.cy, g) }, p.images.filter { inPolygon(it.x + it.w / 2, it.y + it.h / 2, g) })
        st.sel = n.takeIf { !it.empty }
    }
    private fun pick(p: Page, x: Float, y: Float): Sel? {
        p.texts.lastOrNull { TextRender.box(it).grow(8f).has(x, y) }?.let { return Sel(p.id, texts = listOf(it)) }
        p.strokes.lastOrNull { it.hit(x, y, 10 * dp / s) }?.let { return Sel(p.id, strokes = listOf(it)) }
        return p.images.lastOrNull { Sel.imageBox(it).has(x, y) }?.let { Sel(p.id, images = listOf(it)) }
    }
    private fun tapAt(x: Float, y: Float) {
        if (y > total - ADD_H - GAP / 2) return onAddPage()
        val i = pageAt(y); val p = st.pages.getOrNull(i) ?: return; val py = y - tops[i]
        if (Audio.playing != null) { p.strokes.lastOrNull { it.time > 0 && it.hit(x, py, 12 * dp / s) }?.let { return onRecordingAt(it.time) } }
        if (prefs.tool == Tool.TEXT.name && x in 0f..PAGE_W && py in 0f..p.h) onText(p.id, x, py, p.texts.lastOrNull { TextRender.box(it).grow(8f).has(x, py) })
    }

    // ---------------------------------------------------------------- Laserpointer
    private class Trail { val p = FloatList(); val t = ArrayList<Long>(); fun add(x: Float, y: Float) { p.add(x); p.add(y); t.add(System.currentTimeMillis()) } }
    private val laser = ArrayList<Trail>()
    private fun drawLaser(c: Canvas) {
        if (laser.isEmpty()) return
        val now = System.currentTimeMillis(); laser.removeAll { now - it.t.last() > LASER_MS && !(writing && it === laser.last()) }
        laser.forEach { t -> for (i in 0 until t.t.size) { val a = 1f - (now - t.t[i]) / LASER_MS.toFloat(); if (a <= 0 && !(writing && i == t.t.size - 1 && t === laser.last())) continue; val al = (max(a, .2f) * 255).toInt()
            line.color = prefs.laser; val x = t.p[2 * i]; val y = t.p[2 * i + 1]; val px = if (i > 0) t.p[2 * i - 2] else x; val py = if (i > 0) t.p[2 * i - 1] else y
            line.alpha = al / 4; line.strokeWidth = 12 * dp / s; c.drawLine(px, py, x + .01f, y, line); line.alpha = al; line.strokeWidth = 4 * dp / s; c.drawLine(px, py, x + .01f, y, line) } }
        postInvalidateOnAnimation()
    }

    // ---------------------------------------------------------------- Eingaben verteilen
    private var penId = false; private var lastPen = 0L
    private var ignore = false
    private var decided = false; private var wantErase = false

    private fun button(e: MotionEvent) = SPen.button || e.buttonState and (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_STYLUS_SECONDARY or MotionEvent.BUTTON_SECONDARY or MotionEvent.BUTTON_TERTIARY) != 0 || e.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (s == 0f) return false
        val type = e.getToolType(0); val pen = type == MotionEvent.TOOL_TYPE_STYLUS || type == MotionEvent.TOOL_TYPE_ERASER || type == MotionEvent.TOOL_TYPE_MOUSE
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            onTouch(); fling = null
            if (pen) { requestUnbufferedDispatch(e); if (!prefs.penSeen && type != MotionEvent.TOOL_TYPE_MOUSE) { prefs.penSeen = true; prefs.penOnly = true } }
        }
        if (pen) {
            lastPen = e.eventTime
            if (prefs.tool == Tool.HAND.name && !button(e)) return finger(e)
            runCatching { predictor?.record(e) }
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { settleNow(); penId = true; decided = false; penDown(e, button(e)) }
                MotionEvent.ACTION_MOVE -> if (penId) {
                    // Manche Stifte melden die Taste erst kurz nach dem Aufsetzen
                    if (!decided) { if (!erasing && button(e) && live != null) { live = null; ui.removeCallbacks(hold); penDown(e, true) }; if ((live?.xy?.size ?: 99) > 6) decided = true }
                    penMove(e)
                }
                MotionEvent.ACTION_UP -> if (penId) { penId = false; penUp(e, false) }
                MotionEvent.ACTION_CANCEL -> if (penId) { penId = false; penUp(e, true) }
            }
            return true
        }
        return finger(e)
    }
    private fun settleNow() { if (!settled) settle() }

    override fun onHoverEvent(e: MotionEvent): Boolean {
        if (e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS || e.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER) {
            lastPen = e.eventTime
            val show = e.actionMasked != MotionEvent.ACTION_HOVER_EXIT && (prefs.tool == Tool.ERASER.name || button(e))
            if (show || eraserAt != null) { eraserAt = if (show) Pt(wx(e.x), wy(e.y)) else null; invalidate() }
            return true
        }
        return super.onHoverEvent(e)
    }

    // Finger: blättern, zoomen, Zwei-Finger-Tipp = rückgängig, Drei-Finger-Tipp = wiederholen
    private var fx = 0f; private var fy = 0f; private var fd = 0f; private var fingers = 0; private var fmoved = false; private var fdown = 0L
    private var fdraw = false; private var rulerHit = Ruler.Hit.NONE; private var selDrag = false
    private var vx = 0f; private var vy = 0f; private var vt = 0L; private var lastTap = 0L

    private fun finger(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // Handballen: kurz nach dem Stift zählt keine Berührung
                ignore = e.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER && e.eventTime - lastPen < 250; if (ignore) return true
                fdown = e.eventTime; fingers = 1; fmoved = false; fdraw = false; selDrag = false; downX = e.x; downY = e.y
                rulerHit = ruler.hit(wx(e.x), wy(e.y), s); if (rulerHit == Ruler.Hit.EDGE && prefs.penOnly) rulerHit = Ruler.Hit.MOVE
                if (rulerHit != Ruler.Hit.MOVE && rulerHit != Ruler.Hit.TURN) {
                    val m = selHit(wx(e.x), wy(e.y)); if (m != null) { selDrag = true; startMove(m) }
                    else if (!prefs.penOnly && prefs.tool != Tool.HAND.name) { fdraw = true; settleNow(); penDown(e, false) }
                }
                fx = e.x; fy = e.y; vx = 0f; vy = 0f; vt = e.eventTime
            }
            MotionEvent.ACTION_POINTER_DOWN -> { if (ignore) return true; fingers = max(fingers, e.pointerCount); if (fdraw) { fdraw = false; penUp(e, true) }; if (selDrag) { selDrag = false; move = null; st.cancelLive() }; focus(e, -1) }
            MotionEvent.ACTION_MOVE -> {
                if (ignore) return true
                if (fdraw) { penMove(e); return true }
                if (selDrag) { if (hypot(e.x - downX, e.y - downY) > slop) fmoved = true; if (fmoved) dragSel(wx(e.x), wy(e.y)); return true }
                if (e.pointerCount == 1 && rulerHit != Ruler.Hit.NONE && ruler.visible) {
                    if (rulerHit == Ruler.Hit.TURN) ruler.turnTo(wx(e.x), wy(e.y)) else { ruler.x += (e.x - fx) / s; ruler.y += (e.y - fy) / s }
                    fx = e.x; fy = e.y; fmoved = true; invalidate(); return true
                }
                var cx = 0f; var cy = 0f; for (i in 0 until e.pointerCount) { cx += e.getX(i); cy += e.getY(i) }; cx /= e.pointerCount; cy /= e.pointerCount
                val d = if (e.pointerCount > 1) hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)) else 0f
                if (!fmoved) { if (hypot(cx - fx, cy - fy) < slop && abs(d - fd) < slop * 1.5f) return true; fmoved = true; fx = cx; fy = cy; fd = d; settled = false; return true }
                settled = false
                if (e.pointerCount > 1 && fd > 0) { val n = (s * d / fd).coerceIn(fit * .5f, fit * 10f); tx = cx - (cx - tx) * n / s; ty = cy - (cy - ty) * n / s; s = n }
                tx += cx - fx; ty += cy - fy; val dt = max(1L, e.eventTime - vt); vx = vx * .6f + (cx - fx) / dt * .4f; vy = vy * .6f + (cy - fy) / dt * .4f; vt = e.eventTime
                fx = cx; fy = cy; fd = d; clamp(); moved()
            }
            MotionEvent.ACTION_POINTER_UP -> if (!ignore) focus(e, e.actionIndex)
            MotionEvent.ACTION_UP -> {
                if (ignore) return true
                if (fdraw) { fdraw = false; penUp(e, false); return true }
                if (selDrag) { selDrag = false; writing = false; if (fmoved) dropSel() else { move = null; st.cancelLive() }; refresh(); return true }
                if (!fmoved && e.eventTime - fdown < 350) {
                    when (fingers) {
                        1 -> { if (st.sel != null) st.sel = null else if (e.eventTime - lastTap < 300) { if (abs(s / fit - 1) > .03f) fitWidth() else zoomTo(e.x, e.y, fit * 2) } else tapAt(wx(e.x), wy(e.y)); lastTap = e.eventTime }
                        2 -> st.undo(); 3 -> st.redo()
                    }
                } else if (fmoved && rulerHit == Ruler.Hit.NONE) {
                    // Nahe der Seitenbreite einrasten
                    if (abs(s / fit - 1) in .001f..<.06f && fingers > 1) { val k = fit / s; ty = height / 2f - (height / 2f - ty) * k; s = fit; clamp() }
                    if (e.eventTime - vt < 60 && hypot(vx, vy) > .15f) { fling = floatArrayOf(vx * 700, vy * 700); flingT = System.nanoTime(); postOnAnimation(flinger) } else { moved() }
                }
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { if (fdraw) { fdraw = false; penUp(e, true) }; if (selDrag) { selDrag = false; move = null; st.cancelLive() }; moved() }
        }
        return true
    }
    private fun focus(e: MotionEvent, skip: Int) {
        var cx = 0f; var cy = 0f; var n = 0; for (i in 0 until e.pointerCount) if (i != skip) { cx += e.getX(i); cy += e.getY(i); n++ }
        if (n == 0) return; fx = cx / n; fy = cy / n; val a = (0 until e.pointerCount).filter { it != skip }; fd = if (n > 1) hypot(e.getX(a[0]) - e.getX(a[1]), e.getY(a[0]) - e.getY(a[1])) else 0f; vx = 0f; vy = 0f
    }
    private fun zoomTo(x: Float, y: Float, n: Float) { tx = x - (x - tx) * n / s; ty = y - (y - ty) * n / s; s = n; clamp(); moved(); settle() }

    private var fling: FloatArray? = null; private var flingT = 0L
    private val flinger = object : Runnable { override fun run() {
        val f = fling ?: return; val now = System.nanoTime(); val dt = min(.05f, (now - flingT) / 1e9f); flingT = now
        tx += f[0] * dt; ty += f[1] * dt; val k = exp(-4.6f * dt); f[0] *= k; f[1] *= k; clamp(); moved()
        if (hypot(f[0], f[1]) < 20) { fling = null; settle() } else postOnAnimation(this)
    } }

    companion object { const val GAP = 28f; const val ADD_H = 150f; const val HOLD = 480L; const val LASER_MS = 700L }
}
