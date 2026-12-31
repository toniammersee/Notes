package de.toniammersee.notes

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import de.toniammersee.notes.core.*
import de.toniammersee.notes.data.*
import de.toniammersee.notes.ink.*
import de.toniammersee.notes.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import kotlin.math.sin

const val TAB = "w1205dp-h753dp-land-xhdpi"
const val PHONE = "w384dp-h832dp-port-xhdpi"

abstract class UiBase {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    protected val repo get() = App.it.repo; protected val prefs get() = App.it.prefs

    protected fun shot(n: String) { val d = System.getenv("SHOTS") ?: return; idle(); val v = rule.activity.window.decorView; val roots = android.view.inspector.WindowInspector.getGlobalWindowViews(); val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        rule.runOnUiThread { roots.forEachIndexed { i, r -> val lp = r.layoutParams as android.view.WindowManager.LayoutParams; val pop = lp.type in 1000..1999; if (i > 0 && !pop) c.drawColor(0x99000000.toInt()); c.save(); if (pop) c.translate(lp.x.toFloat(), lp.y.toFloat()) else if (i > 0) c.translate((v.width - r.width) / 2f, (v.height - r.height) / 2f); r.draw(c); c.restore() } }; File(d).mkdirs(); File(d, "$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    protected fun idle() { repeat(12) { rule.waitForIdle(); Thread.sleep(40); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(60)) }; rule.waitForIdle() }

    protected fun script(x: Float, y: Float, words: Int, color: Int = 0xFF111111.toInt()): List<Stroke> { val r = java.util.Random((x + y).toLong()); var cx = x; return (0 until words).flatMap { val len = 3 + r.nextInt(6); val pts = FloatList(); val pr = FloatList(); for (i in 0..len * 10) { val t = i / 10f * 6.28f; pts.add(cx + i * 1.7f + 6 * kotlin.math.cos(t)); pts.add(y - 9 * sin(t) * (if ((i / 10 + it) % 3 == 0) 2.1f else 1f)); pr.add(.35f + .3f * sin(t)) }; cx += len * 17 + 26; listOf(Stroke(pts.toArray(), color, 3f, PenKind.FOUNTAIN, pr.toArray())) } }
    protected fun seed() = rule.runOnUiThread {
        val l = listOf("Mathematik" to "M", "Biologie" to "Bio", "Englisch" to "E", "Geschichte" to "G", "Physik" to "Ph").mapIndexed { i, (n, k) -> Subject("s$i", n, SUBJECT_COLORS[listOf(0, 6, 4, 5, 2)[i]], k, order = i).also { repo.putSubject(it) } }
        val g = functionGraph("x^2-4", -5.0, 5.0, emptyList(), false, 0xFF1565C0.toInt())
        val p1 = Page(strokes = script(150f, 178f, 5, 0xFF1565C0.toInt()) + Stroke(floatArrayOf(145f, 178f, 560f, 178f), 0xFFFFEB3B.toInt(), 42f, PenKind.HIGHLIGHTER) + script(150f, 258f, 7) + script(150f, 338f, 6) + script(150f, 418f, 7) + g.strokes.map { it.transformed(Xf(0f, 0f, 60f, 330f, .85f)) }, texts = g.texts.map { it.transformed(Xf(0f, 0f, 60f, 330f, .85f)) }, paper = Paper.GRID_MARGIN, mark = true)
        listOf("Analysis: Kurven" to 0, "Zellbiologie" to 1, "Shakespeare, Macbeth" to 2, "Weimarer Republik" to 3, "Induktion" to 4, "Stochastik" to 0).reversed().forEach { (t, i) -> repo.newBook(t, l[i].id, Paper.GRID, if (t.startsWith("Ana")) listOf(p1, Page(strokes = script(150f, 200f, 6), paper = Paper.GRID_MARGIN), Page(paper = Paper.DOTS)) else List(2 + i) { Page() }); Thread.sleep(2) }
    }

    /** Zurück-Taste im obersten kleinen Fenster */
    protected fun closeDrop() { val w = android.view.inspector.WindowInspector.getGlobalWindowViews().last(); rule.runOnUiThread { listOf(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP).forEach { w.dispatchKeyEvent(android.view.KeyEvent(it, android.view.KeyEvent.KEYCODE_BACK)) } }; idle() }
    protected lateinit var v: InkView; protected var t = 1000L
    protected fun find(x: View): InkView? = if (x is InkView) x else (x as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
    protected fun open(title: String) { rule.runOnUiThread { rule.activity.nav.openBook(repo.books.first { it.title.startsWith(title) }.id) }; idle(); v = find(rule.activity.window.decorView)!! }
    protected fun ev(a: Int, pts: List<Pair<Float, Float>>, tool: Int, btn: Int = 0, p: Float = .5f) { t += 8; val pp = pts.mapIndexed { i, _ -> MotionEvent.PointerProperties().apply { id = i; toolType = tool } }.toTypedArray(); val pc = pts.map { MotionEvent.PointerCoords().apply { x = it.first; y = it.second; pressure = p; size = 1f } }.toTypedArray(); val e = MotionEvent.obtain(1000, t, a, pts.size, pp, pc, 0, btn, 1f, 1f, 1, 0, android.view.InputDevice.SOURCE_STYLUS, 0); rule.runOnUiThread { v.dispatchTouchEvent(e) }; e.recycle() }
    protected fun drag(pts: List<Pair<Float, Float>>, tool: Int = MotionEvent.TOOL_TYPE_STYLUS, btn: Int = 0) { ev(MotionEvent.ACTION_DOWN, pts.take(1), tool, btn); pts.drop(1).forEach { ev(MotionEvent.ACTION_MOVE, listOf(it), tool, btn) }; ev(MotionEvent.ACTION_UP, listOf(pts.last()), tool); idle() }
    protected fun line(ax: Float, ay: Float, bx: Float, by: Float, n: Int = 20) = (0..n).map { ax + (bx - ax) * it / n to ay + (by - ay) * it / n }

}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = TAB)
class UiAreaTest : UiBase() {
    @Test fun startUndHefte() {
        rule.onNodeWithText("Dein erstes Heft").assertExists(); shot("leer"); seed(); idle(); shot("hefte")
        rule.onNodeWithText("Alle Fächer").performClick(); shot("faecher"); rule.onNodeWithText("Biologie").performClick(); idle(); rule.onNodeWithText("Zellbiologie").assertExists(); rule.onNodeWithText("Stochastik").assertDoesNotExist(); rule.onNodeWithText("Biologie").performClick(); rule.onNodeWithText("Alle Fächer").performClick(); idle()
        rule.onNode(hasSetTextAction()).performTextInput("Macb"); idle(); rule.onNodeWithText("Stochastik").assertDoesNotExist(); rule.onNodeWithText("Shakespeare, Macbeth").assertExists(); rule.onNodeWithText("Hefte").performClick(); idle()
        rule.onNodeWithText("Aufgaben").performClick(); shot("aufgaben"); rule.onNodeWithText("Anmelden").assertExists(); rule.onNodeWithContentDescription("Schließen").performClick()
        rule.onNodeWithText("Neues Heft").performClick(); shot("neu"); rule.onNodeWithText("Heft anlegen").performClick(); idle(); assertEquals(7, repo.books.size); rule.onNodeWithText("1/1").assertExists(); rule.onNodeWithContentDescription("Zurück").performClick(); idle(); rule.onNodeWithText("Stochastik").assertExists()
    }
    @Test fun nächsteStunde() { seed(); val d = LocalDate.now().plusDays(1); rule.runOnUiThread { App.it.hub.javaClass.getDeclaredMethod("setLessons", List::class.java).apply { isAccessible = true }.invoke(App.it.hub, listOf(Lesson(d, 585, 630, "Mathematik", "M", "204", false, false, false, ""))) }; idle(); shot("stunde"); rule.onNodeWithText("Nächste Stunde: Mathematik, morgen 09:45, Raum 204").assertExists(); rule.onNodeWithText("Nächste Stunde", substring = true).performClick(); idle(); assertEquals("Analysis: Kurven", repo.book(rule.activity.nav.open.single())!!.title) }
    @Test @Config(qualifiers = "w753dp-h1205dp-port-xhdpi") fun hochkant() { seed(); shot("hoch-hefte"); open("Analysis"); shot("hoch-heft"); listOf("Zurück", "Stift", "Marker", "Radierer", "Auswählen", "Text", "Rückgängig", "Einfügen", "Mehr").forEach { rule.onNodeWithContentDescription(it).assertIsDisplayed() } }
    @Test fun alleBereiche() { seed(); rule.runOnUiThread { repo.grades.save(GradeData(listOf(GradeSubject("Mathematik", listOf(12, 13, -1, -1), abi = true), GradeSubject("Englisch", listOf(9, 4, -1, -1))))); repo.putCard(Card(frontText = "Was ist die Ableitung von sin x?", backText = "cos x", subject = "s0")) }
        listOf("Noten" to "noten", "Karten" to "karten").forEach { (t, n) -> rule.onAllNodesWithText(t)[0].performClick(); shot(n) }; rule.onNodeWithContentDescription("Einstellungen").performClick(); shot("einstellungen")
        rule.runOnUiThread { prefs.theme = 1 }; rule.onNodeWithText("Hefte").performClick(); idle(); assertTrue(androidx.core.view.WindowCompat.getInsetsController(rule.activity.window, rule.activity.window.decorView).isAppearanceLightStatusBars); shot("hefte-hell"); rule.onAllNodesWithText("Karten")[0].performClick(); rule.onNodeWithText("1 Karte lernen").performClick(); idle(); rule.onNodeWithText("Umdrehen").performClick(); rule.onNodeWithText("Gewusst").performClick(); idle(); assertEquals(1, repo.cards[0].box); rule.onNodeWithText("Geschafft").assertExists() }

}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = TAB)
class UiInkTest : UiBase() {
    @Test fun schreibenRadierenAuswählen() {
        seed(); open("Weimar"); val st = v.st; assertEquals(0, st.pages[0].strokes.size); drag(line(400f, 500f, 900f, 520f)); assertEquals(1, st.pages[0].strokes.size); assertTrue("Stift erkannt", prefs.penOnly); val s = st.pages[0].strokes[0]; assertEquals(PenKind.FOUNTAIN, s.kind); assertTrue(s.pressure); assertEquals(400f / (v.width / 1000f), s.xy[0], .5f)
        drag(line(400f, 700f, 900f, 720f)); drag(line(600f, 450f, 600f, 560f), btn = MotionEvent.BUTTON_STYLUS_PRIMARY); assertEquals("Stifttaste radiert den ersten Strich", 1, st.pages[0].strokes.size); rule.runOnUiThread { st.undo() }; assertEquals(2, st.pages[0].strokes.size)
        rule.onNodeWithContentDescription("Auswählen").performClick(); drag(line(350f, 420f, 1000f, 420f) + line(1000f, 420f, 1000f, 600f) + line(1000f, 600f, 350f, 600f) + line(350f, 600f, 350f, 430f)); assertEquals(1, st.sel?.strokes?.size); val y0 = st.sel!!.box.t; shot("auswahl"); drag(line(650f, 510f, 650f, 910f)); assertEquals(y0 + 400f / (v.width / 1000f), st.sel!!.box.t, 1f); assertEquals(2, st.pages[0].strokes.size); rule.onNodeWithContentDescription("Mehr zur Auswahl").performClick(); shot("auswahl-mehr"); rule.onNodeWithText("Doppeln").performClick(); idle(); assertEquals(3, st.pages[0].strokes.size); rule.onNodeWithContentDescription("Löschen").performClick(); idle(); assertEquals(2, st.pages[0].strokes.size); rule.runOnUiThread { st.undo(); st.undo() }; idle(); drag(line(350f, 820f, 1000f, 820f) + line(1000f, 820f, 1000f, 1000f) + line(1000f, 1000f, 350f, 1000f) + line(350f, 1000f, 350f, 830f)); assertEquals(1, st.sel?.strokes?.size); rule.onNodeWithContentDescription("Löschen").performClick(); idle(); assertEquals(1, st.pages[0].strokes.size)
        // Finger blättert und schreibt nicht; Zwei-Finger-Tipp macht rückgängig
        t += 1000; drag(line(800f, 900f, 800f, 300f), MotionEvent.TOOL_TYPE_FINGER); assertEquals(1, st.pages[0].strokes.size); t += 1000; val f = MotionEvent.TOOL_TYPE_FINGER; ev(MotionEvent.ACTION_DOWN, listOf(500f to 500f), f); ev(MotionEvent.ACTION_POINTER_DOWN or (1 shl 8), listOf(500f to 500f, 700f to 500f), f); ev(MotionEvent.ACTION_POINTER_UP or (1 shl 8), listOf(500f to 500f, 700f to 500f), f); ev(MotionEvent.ACTION_UP, listOf(500f to 500f), f); idle(); assertEquals(2, st.pages[0].strokes.size)
        rule.runOnUiThread { st.save() }; val r = Repo(rule.activity, repo.root); assertEquals(2, r.page(st.pages[0].id)!!.strokes.size)
    }
    @Test @Config(qualifiers = PHONE) fun handy() { seed(); shot("handy-hefte"); prefs.penOnly = true; open("Analysis"); shot("handy-heft"); rule.onNodeWithContentDescription("Radierer").performScrollTo().performClick(); shot("handy-radierer"); rule.onNodeWithContentDescription("Stift").performClick(); rule.onNodeWithContentDescription("Stift einstellen").performClick(); shot("handy-stift"); rule.onNodeWithText("Fineliner").performClick(); idle(); assertEquals(PenKind.FINELINER.name, prefs.penKind) }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = TAB)
class UiEditorTest : UiBase() {
    @Test fun heftAnsicht() { seed(); prefs.penOnly = true; prefs.pens = listOf(Pen(PenKind.FOUNTAIN, 0xFF1565C0.toInt(), 3f)); open("Analysis"); shot("heft"); fun more(t: String) { rule.onNodeWithContentDescription("Mehr").performClick(); idle(); rule.onNodeWithText(t).performClick(); idle() }; rule.onNodeWithContentDescription("Mehr").performClick(); shot("mehr"); rule.onNodeWithText("Geodreieck").performClick(); idle(); assertTrue(v.rulerOn); shot("geodreieck"); more("Geodreieck weglegen"); assertFalse(v.rulerOn)
        rule.onNodeWithContentDescription("Stift einstellen").performClick(); shot("stift"); rule.onNodeWithContentDescription("Dicker").performClick(); idle(); assertEquals(4f, prefs.penWidth, 0f); rule.onAllNodesWithContentDescription("Stiftfarbe")[7].performClick(); idle(); assertEquals(Prefs.PEN_COLORS[4], prefs.penColor); assertTrue(prefs.penColor in prefs.quick()); assertEquals(3, prefs.quick().size); closeDrop()
        more("Diese Seite …"); shot("seite"); rule.onNodeWithText("Lesezeichen entfernen").performClick(); idle(); assertFalse(v.st.pages[0].mark)
        rule.onNodeWithContentDescription("Seitenübersicht").performClick(); idle(); shot("seiten"); rule.onAllNodesWithContentDescription("Schließen")[0].performClick(); rule.onNodeWithContentDescription("Einfügen").performClick(); shot("einfuegen"); rule.onNodeWithText("Funktionsgraph").performClick(); rule.mainClock.advanceTimeBy(400); rule.waitUntil(8000) { rule.mainClock.advanceTimeBy(50); rule.onAllNodes(hasText("Einfügen") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }; shot("graph"); val before = v.st.pages[0].strokes.size; rule.onNodeWithText("Einfügen").performClick(); idle(); assertTrue(v.st.pages[0].strokes.size > before)
        more("Zweites Heft daneben"); rule.onNodeWithText("Zellbiologie").performClick(); shot("zwei"); rule.runOnUiThread { prefs.darkPaper = true }; shot("zwei-dunkel") }
    @Test fun einfügen() { seed(); prefs.penOnly = true; open("Weimar"); val st = v.st; fun ins(n: String) { rule.onNodeWithContentDescription("Einfügen").performClick(); idle(); rule.onNodeWithText(n).performClick(); idle() }; fun ok(t: String) { rule.onNode(hasText(t) and isEnabled() and hasClickAction()).performClick(); idle() }
        ins("Formel"); rule.onNode(hasSetTextAction()).performTextInput("x = (-b + sqrt(b^2-4ac))/(2a)"); shot("formel"); ok("Einfügen"); assertEquals(1, st.pages[0].images.size)
        ins("Tabelle"); shot("tabelle"); ok("Einfügen"); assertTrue(st.pages[0].strokes.size >= 7)
        ins("Taschenrechner"); rule.onNode(hasSetTextAction()).performTextInput("12*(3+4)"); shot("rechner"); ok("Ins Heft schreiben"); assertTrue(st.pages[0].texts.any { it.text == "12*(3+4) = 84" })
        rule.onNodeWithContentDescription("Text").performClick(); drag(listOf(400f to 900f, 400f to 900f)); rule.onNode(hasSetTextAction()).performTextInput("Hyperinflation 1923"); shot("text"); ok("Fertig"); assertTrue(st.pages[0].texts.any { it.text.startsWith("Hyper") }); shot("eingefuegt") }
}
