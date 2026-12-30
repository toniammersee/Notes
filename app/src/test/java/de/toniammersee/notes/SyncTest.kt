package de.toniammersee.notes

import androidx.test.core.app.ApplicationProvider
import de.toniammersee.notes.core.*
import de.toniammersee.notes.data.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Verhält sich wie Firestore: Vorbedingungen, alles oder nichts, höchstens 1 MiB je Dokument und 10 MiB je Schreibvorgang */
class FakeStore : Store {
    class D(val r: HashMap<String, Any>, var rev: String, var time: String)
    val docs = HashMap<String, D>(); var n = 0; var fail: ((List<Write>) -> Boolean)? = null; var before: (() -> Unit)? = null
    override fun get(doc: String) = docs[doc]?.let { Doc(HashMap(it.r), it.rev, it.time) }
    override fun commit(w: List<Write>) {
        guard(w); before?.let { before = null; it() }
        if (fail?.invoke(w) == true) throw CloudError("offline", offline = true)
        assertTrue(w.size <= 500); assertTrue(w.filterIsInstance<Write.Put>().sumOf { p -> p.r.values.sumOf { (it as? ByteArray)?.size ?: it.toString().length } } * 4 / 3 < 10_000_000)
        w.filterIsInstance<Write.Put>().forEach { if (it.ifTime != null && (docs[it.doc]?.time ?: "") != it.ifTime) throw CloudError("Konflikt", conflict = true) }
        w.forEach { x -> when (x) { is Write.Del -> docs.remove(x.doc); is Write.Put -> { assertTrue(x.doc.length <= 64); assertTrue(x.rev.length <= 64); val d = docs.getOrPut(x.doc) { D(HashMap(), "", "") }; x.r.forEach { (k, v) -> if (v == null) d.r.remove(k) else d.r[k] = v }; d.rev = x.rev; d.time = "t${++n}"
            assertTrue(d.r.entries.sumOf { (k, v) -> k.length + ((v as? ByteArray)?.size ?: v.toString().length) } < 1_048_000) } } }
    }
}

@RunWith(RobolectricTestRunner::class)
class SyncTest {
    private val store = FakeStore()
    private inner class Dev(n: String) { val repo = Repo(ApplicationProvider.getApplicationContext(), File.createTempFile("dev$n", "").let { it.delete(); it }); var sy = Sync(repo, store, "u"); fun run() { Thread.sleep(3); sy.run() }; fun restart() { sy = Sync(repo, store, "u") }; fun page(i: Int = 0) = repo.page(repo.books[0].pages[i])!!
        fun draw(i: Int, x: Float) { Thread.sleep(3); repo.savePage(page(i).let { it.copy(strokes = it.strokes + Stroke(floatArrayOf(x, x, x + 9, x + 9), 1, 2f)) }); repo.putBook(repo.books[0], true) } }
    private val a = Dev("a"); private val b = Dev("b")
    private fun xs(d: Dev, i: Int = 0) = d.page(i).strokes.map { it.xy[0].toInt() }

    @Test fun `Heft kommt mit Bild auf dem zweiten Gerät an`() {
        val f = a.repo.files.put(ByteArray(2_500_000) { (it * 31).toByte() }, "png"); val s = Subject(name = "Mathe", color = 7); a.repo.putSubject(s)
        a.repo.newBook("H", s.id, Paper.GRID, listOf(Page(strokes = listOf(Stroke(floatArrayOf(1f, 1f, 5f, 5f), 1, 2f)), images = listOf(ImageBox(f, 0f, 0f, 9f, 9f))), Page())); a.repo.putCard(Card(front = f, backText = "B")); a.run(); b.run()
        assertEquals(a.repo.books, b.repo.books); assertEquals(listOf(1), xs(b)); assertTrue(b.repo.files.has(f)); assertArrayEquals(a.repo.files.file(f).readBytes(), b.repo.files.file(f).readBytes()); assertEquals("Mathe", b.repo.subjects[0].name); assertEquals("B", b.repo.cards[0].backText)
        val n = store.n; a.run(); b.run(); assertEquals("ohne Änderung wird nichts geschrieben", n, store.n)
    }
    @Test fun `Änderungen laufen in beide Richtungen`() { a.repo.newBook("H", "", Paper.GRID, listOf(Page(), Page())); a.run(); b.run(); b.draw(0, 10f); b.run(); a.run(); assertEquals(listOf(10), xs(a)); a.draw(1, 20f); a.run(); b.restart(); b.run(); assertEquals(listOf(20), xs(b, 1)) }
    @Test fun `verschiedene Seiten gleichzeitig geändert`() { a.repo.newBook("H", "", Paper.GRID, listOf(Page(), Page())); a.run(); b.run(); a.draw(0, 10f); b.draw(1, 20f); a.run(); b.run(); a.run(); for (d in listOf(a, b)) { assertEquals(2, d.repo.books[0].pages.size); assertEquals(listOf(10), xs(d, 0)); assertEquals(listOf(20), xs(d, 1)) } }
    @Test fun `dieselbe Seite gleichzeitig geändert behält beide Fassungen`() { a.repo.newBook("H", "", Paper.GRID); a.run(); b.run(); a.draw(0, 10f); b.draw(0, 20f); a.run(); b.run(); a.run(); for (d in listOf(a, b)) { assertEquals(2, d.repo.books[0].pages.size); assertEquals(setOf(10, 20), setOf(xs(d, 0)[0], xs(d, 1)[0])) }; assertEquals(a.repo.books[0].pages, b.repo.books[0].pages) }
    @Test fun `neue Seiten auf beiden Geräten bleiben`() { a.repo.newBook("H", "", Paper.GRID); a.run(); b.run(); for (d in listOf(a, b)) { val p = d.repo.savePage(Page()); d.repo.putBook(d.repo.books[0].let { it.copy(pages = it.pages + p.id) }, true); Thread.sleep(3) }; a.run(); b.run(); a.run(); assertEquals(3, a.repo.books[0].pages.size); assertEquals(a.repo.books[0].pages, b.repo.books[0].pages); b.repo.books[0].pages.forEach { assertNotNull(a.repo.page(it)); assertNotNull(b.repo.page(it)) } }
    @Test fun `gelöschte Seite und gelöschtes Heft verschwinden überall`() { a.repo.newBook("H", "", Paper.GRID, listOf(Page(), Page())); a.run(); b.run(); a.repo.putBook(a.repo.books[0].let { it.copy(pages = it.pages.take(1)) }); a.run(); b.run(); assertEquals(1, b.repo.books[0].pages.size); assertEquals(1, store.docs.keys.count { it.startsWith("c_notes_p_") }); b.repo.deleteBook(b.repo.books[0].id); b.run(); a.run(); assertEquals(0, a.repo.books.size); assertEquals(0, store.docs.keys.count { it.startsWith("c_notes_p_") || it.startsWith("c_notes_b_") }); a.run(); b.run(); assertEquals(0, a.repo.books.size) }
    @Test fun `Abbruch mitten im Hochladen verliert nichts`() { a.repo.newBook("H", "", Paper.GRID, listOf(Page(strokes = listOf(Stroke(floatArrayOf(3f, 3f, 5f, 5f), 1, 2f))))); store.fail = { w -> w.any { it.doc.startsWith("c_notes_b_") } }; assertThrows(CloudError::class.java) { a.run() }; b.run(); assertEquals(0, b.repo.books.size); store.fail = null; a.restart(); a.run(); b.run(); assertEquals(listOf(3), xs(b)) }
    @Test fun `gleichzeitiges Schreiben wird bemerkt`() { a.repo.newBook("H", "", Paper.GRID, listOf(Page(), Page())); a.run(); b.run(); a.draw(0, 10f); b.draw(1, 20f); store.before = { b.run() }; a.run(); b.run(); for (d in listOf(a, b)) { assertEquals(listOf(10), xs(d, 0)); assertEquals(listOf(20), xs(d, 1)) } }
    @Test fun `großes Heft wird aufgeteilt`() { val r = java.util.Random(3); val pg = List(8) { Page(strokes = List(2500) { Stroke(FloatArray(400) { r.nextFloat() * 1000 }, 1, 2f) }) }; a.repo.newBook("G", "", Paper.GRID, pg); a.run(); b.run(); assertEquals(8, b.repo.books[0].pages.size); (0..7).forEach { assertEquals(2500, b.page(it).strokes.size) } }
}
