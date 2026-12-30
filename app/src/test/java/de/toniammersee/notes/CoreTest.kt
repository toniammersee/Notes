package de.toniammersee.notes

import de.toniammersee.notes.core.*
import de.toniammersee.notes.data.*
import de.toniammersee.notes.ui.answered
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
class CoreTest {
    private fun wave(n: Int = 200) = Stroke(FloatArray(n * 2) { if (it % 2 == 0) 100 + it * 1.5f else 300 + 40 * sin(it / 10f) }, 0xFF1565C0.toInt(), 3f, PenKind.FOUNTAIN, FloatArray(n) { .3f + .4f * abs(sin(it / 7f)) }, 0, 1234567890123)

    @Test fun `Seite bleibt beim Speichern erhalten`() {
        val p = Page(strokes = listOf(wave(), Stroke(floatArrayOf(-5f, 2000f), -1, 72f, PenKind.HIGHLIGHTER, dash = 2)), texts = listOf(TextBox("Größe\n√2", 1f, 2f, 30f, 5, TextStyle.HAND, true, true)), images = listOf(ImageBox("a.png", 1f, 2f, 3f, 4f, 45f)), h = 900f, pdf = PdfRef("b.pdf", 7), title = "T", mark = true, ocr = "x", ocrFor = 9, ts = 77)
        val b = Codec.encode(p); val q = Codec.decode(b)
        assertEquals(77L, Codec.stamp(b)); assertEquals(p.copy(strokes = emptyList()), q.copy(strokes = emptyList())); assertEquals(2, q.strokes.size)
        p.strokes.zip(q.strokes).forEach { (x, y) -> assertEquals(x.n, y.n); assertEquals(x.color, y.color); assertEquals(x.time, y.time); assertEquals(x.kind, y.kind); assertEquals(x.dash, y.dash); x.xy.zip(y.xy.toList()).forEach { (a, c) -> assertEquals(a, c, .04f) }; x.pr?.zip(y.pr!!.toList())?.forEach { (a, c) -> assertEquals(a, c, .005f) } }
    }
    @Test fun `volle Seite bleibt klein`() { val r = java.util.Random(1); val p = Page(strokes = List(900) { wave(60).let { s -> s.with(xy = FloatArray(s.xy.size) { i -> s.xy[i] + r.nextFloat() }) } }); assertTrue(Codec.encode(p).size < 260_000) }

    @Test fun `Formen werden erkannt`() {
        val line = FloatArray(80) { if (it % 2 == 0) 100f + it * 5 else 200f + (it % 3) }; assertEquals(4, recognize(line)!!.size)
        val circle = FloatArray(160) { val a = it / 2 / 80f * 6.28f; if (it % 2 == 0) 400 + 150 * cos(a) + it % 5 else 400 + 150 * sin(a) - it % 3 }; assertEquals(146, recognize(circle)!!.size)
        val rect = densify(floatArrayOf(100f, 100f, 400f, 104f, 397f, 300f, 102f, 298f, 101f, 103f)); val o = recognize(rect)!!; assertEquals(100f, o[0], 6f); assertEquals(100f, o[1], 6f)
        val tri = densify(floatArrayOf(300f, 100f, 500f, 400f, 100f, 390f, 298f, 104f)); assertNotNull(recognize(tri)); assertNull(recognize(wave().xy.let { a -> FloatArray(a.size) { i -> if (i % 2 == 0) a[i] else 300 + 150 * sin(i / 10f) } }))
    }
    @Test fun `genauer Radierer teilt den Strich`() {
        val s = Stroke(floatArrayOf(0f, 0f, 400f, 0f), 1, 4f, PenKind.FOUNTAIN, floatArrayOf(.2f, .8f)); val r = s.cut(200f, 0f, 10f)
        assertEquals(2, r.size); assertTrue(r[0].box.r <= 189f && r[1].box.l >= 211f); r.forEach { assertEquals(it.n, it.pr!!.size) }; assertSame(s, s.cut(200f, 50f, 10f)[0])
    }
    @Test fun `Verschieben, Drehen und Skalieren`() { val f = Xf(0f, 0f, 10f, 0f, 2f, (Math.PI / 2).toFloat()); assertEquals(10f, f.x(5f, 0f), .001f); assertEquals(10f, f.y(5f, 0f), .001f); val s = Stroke(floatArrayOf(0f, 0f, 100f, 20f), 1, 2f); val a = lineAngle(listOf(s, s))!!; assertEquals(0f, s.transformed(Xf(0f, 0f, angle = -a)).box.h, .1f) }

    @Test fun `Rechner und Kurvendiskussion`() {
        assertEquals(7.0, Calc.eval("1+2*3")!!, 1e-9); assertEquals(1.0, Calc.eval("sin(90)")!!, 1e-9); assertNull(Calc.eval("1+"))
        val a = FunctionGraph.analyze("x^2-4", -5.0, 5.0)!!.lines.joinToString(); assertTrue(a, a.contains("-2") && a.contains("2"))
        assertTrue(functionGraph("1/x", -5.0, 5.0, emptyList(), true, 1).strokes.size > 5); assertEquals(9, table(4, 3, 1).strokes.size)
    }
    @Test fun `Karteikarten wandern durch die Fächer`() { val c = Card(box = 1, due = 0); assertEquals(2, answered(c, true, 1000).box); assertEquals(1000 + 3 * 86_400_000L, answered(c, true, 1000).due); assertEquals(0, answered(c.copy(box = 4), false, 1000).box); val later = c.copy(due = 5000); assertSame(later, answered(later, true, 1000)) }

    // Referenzwert aus der hash-Funktion des Planers (node)
    @Test fun `Aufgaben haben das Format des Planers`() {
        val t = Planer.newTask(" Mathe: S. 12 ", java.time.LocalDate.of(2027, 1, 8), now = 1700000000000); val w = Planer.write(t) as Write.Put; guard(listOf(w)); assertEquals("c_planer_tasks", w.doc)
        val m = w.r[t.id] as Map<*, *>; val o = JSONObject(m["v"] as String); assertEquals("schule", o.getString("area")); assertEquals("2027-01-08", o.getString("due")); assertEquals("Mathe: S. 12", o.getString("title")); assertEquals(Planer.hash(m["v"] as String), m["h"]); assertEquals(false, m["d"]); assertTrue(Regex("[A-Za-z0-9_-]+").matches(t.id))
        assertEquals("2wh2l7", Planer.hash("Größe 1€"))
        val x = Planer.toggled(t, 1700000000001); assertTrue(x.raw.getBoolean("done")); assertEquals(t.title, x.raw.getString("title"))
    }
    @Test fun `schreibt nie in fremde Daten`() {
        for (d in listOf("head", "c_core", "c_planer_events", "c_planer_core", "c_notes_", "c_notes_a/b")) assertThrows(d, IllegalStateException::class.java) { guard(listOf(Write.Put(d, mapOf("a" to mapOf("v" to "")), ""))) }
        assertThrows(IllegalStateException::class.java) { guard(listOf(Write.Del("c_planer_tasks"))) }; assertThrows(IllegalStateException::class.java) { guard(listOf(Write.Put("c_planer_tasks", mapOf("a" to null), ""))) }
    }
    @Test fun `Einmalcode nach RFC 6238`() { assertEquals(94287082 % 1000000, Untis.totp("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", 59_000)); assertEquals(7081804, Untis.totp("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", 1111111109_000) + 7000000) }
    @Test fun `Untis-Stunden`() {
        val l = Untis.fromQr("untis://setschool?url=neilo.webuntis.com&school=My%20School&user=a.b&key=GEZDGNBVGY3TQOJQ&schoolNumber=1")!!; assertEquals("My School", l.school); assertNull(Untis.fromQr("https://example.com"))
        val md = JSONObject("""{"subjects":[{"id":1,"name":"M","longName":"Mathematik"}],"rooms":[{"id":5,"name":"204"},{"id":6,"name":"105"}],"teachers":[]}""")
        fun p(a: String, b: String, x: String = "", room: String = """{"type":"ROOM","id":5,"orgId":5}""") = """{"startDateTime":"2027-01-08T$a","endDateTime":"2027-01-08T$b","elements":[{"type":"SUBJECT","id":1},$room],"is":["$x"]}"""
        val r = Untis.lessons(JSONObject("""{"timetable":{"periods":[${p("08:00Z", "08:45Z")},${p("08:45Z", "09:30Z")},${p("10:00Z", "10:45Z", "CANCELLED")},${p("11:00Z", "11:45Z", "", """{"type":"ROOM","id":6,"orgId":5}""")}]}}"""), md)
        assertEquals(3, r.size); assertEquals(480, r[0].from); assertEquals(570, r[0].to); assertTrue(r[1].off); assertTrue(r[2].changed); assertEquals("Raum geändert, sonst 204", r[2].note); assertEquals(r, Untis.from(Untis.json(r)))
        assertTrue(Hub.matches(Subject(name = "Mathe", color = 0), r[0])); assertTrue(Hub.matches(Subject(name = "Rechnen", color = 0, untis = "M"), r[0])); assertFalse(Hub.matches(Subject(name = "Musik", color = 0), r[0]))
    }
    @Test fun `Noten`() { assertEquals(1.0, Grades.noteOf(900.0), 0.0); assertEquals(4.0, Grades.noteOf(300.0), 0.0); assertEquals(11.0, Grades.hjExact(listOf(GradeEntry(0, 12), GradeEntry(2, 10)), 50), 1e-9) }
    @Test fun `Seitenreihenfolge zusammenführen`() { assertEquals(listOf("a", "x", "b", "c"), Sync.mergeOrder(listOf("a", "b", "c"), listOf("a", "x", "b"), setOf("a", "b"))); assertEquals(listOf("a"), Sync.mergeOrder(listOf("a"), listOf("a", "b"), setOf("a", "b"))) }
}
