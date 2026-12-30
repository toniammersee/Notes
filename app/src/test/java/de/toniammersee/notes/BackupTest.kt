package de.toniammersee.notes

import androidx.test.core.app.ApplicationProvider
import de.toniammersee.notes.core.*
import de.toniammersee.notes.data.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class BackupTest {
    private fun repo() = Repo(ApplicationProvider.getApplicationContext(), File.createTempFile("repo", "").let { it.delete(); it })
    private fun tmp() = File.createTempFile("tmp", "").let { it.delete(); it }
    private fun zip(m: Map<String, String>) = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> m.forEach { (k, v) -> z.putNextEntry(ZipEntry(k)); z.write(v.toByteArray()); z.closeEntry() } } }.toByteArray()
    private val old = mapOf(
        "notebooks/abc-1.json" to """{"id":"abc-1","title":"Analysis","modified":1700000000000,"subject":"s1","fav":true,"trashed":false,"paper":"GRID_MARGIN","cover":0,"pages":[{"strokes":[{"c":-15374912,"w":3,"k":"FOUNTAIN","p":[1.5,2.5,10,20],"pr":[0.4,0.6]},{"c":-5317,"w":72,"k":"HIGHLIGHTER","d":0,"p":[5,5,50,5]},{"c":1,"w":2,"p":[]}],"texts":[{"t":"Hallo","x":10,"y":20,"s":28,"c":-1,"f":"HAND","u":true}],"images":[{"f":"bild.png","x":1,"y":2,"w":30,"h":40}],"title":"Seite A","bm":true,"ocr":"ableitung"},{"strokes":[]}]}""",
        "notebooks/kaputt.json" to "{", "images/bild.png" to "PNGDATEN", "subjects.json" to """[{"id":"s1","name":"Mathe","color":-7488257}]""", "cards.json" to """[{"id":"c1","front":"bild.png","back":"Antwort","subject":"s1","box":2,"due":5,"created":1}]""",
        "grades.json" to """{"subjects":[{"name":"Mathe","hj":[12,-1,-1,-1],"exam":-1,"abi":true}],"double":false,"target":1.5,"kw":50}""", "../boese.txt" to "x")

    @Test fun `alte Sicherung wird vollständig übernommen`() {
        val r = repo(); val t = tmp(); val x = Backup.import(r, zip(old).inputStream(), t); assertEquals(1, x.books); assertEquals(2, x.pages); assertEquals(1, x.cards); assertEquals(1, x.skipped); assertFalse(File(t.parentFile, "boese.txt").exists())
        val b = r.books.single(); assertEquals("Analysis", b.title); assertTrue(b.fav); assertEquals("Mathe", r.subject(b.subject)!!.name); assertEquals(1700000000000, b.edited)
        val p = r.page(b.pages[0])!!; assertEquals(2, p.strokes.size); assertEquals(PenKind.FOUNTAIN, p.strokes[0].kind); assertArrayEquals(floatArrayOf(.4f, .6f), p.strokes[0].pr!!, 0f); assertEquals(PenKind.HIGHLIGHTER, p.strokes[1].kind); assertEquals(TextStyle.HAND, p.texts[0].style); assertTrue(r.files.has(p.images[0].file)); assertEquals("PNGDATEN", r.files.file(p.images[0].file).readText()); assertEquals("ableitung", p.ocr); assertTrue(p.mark); assertEquals(Paper.GRID_MARGIN, p.paper)
        assertEquals("Antwort", r.cards[0].backText); assertEquals(12, r.grades.load().subjects[0].hj[0])
        val y = Backup.import(r, zip(old).inputStream(), tmp()); assertEquals(0, y.books); assertEquals(1, r.books.size); assertEquals(1, r.subjects.size)
    }
    @Test fun `eigene Sicherung hin und zurück`() { val a = repo(); a.putSubject(Subject("s", "Bio", 3)); a.newBook("H", "s", Paper.DOTS, listOf(Page(strokes = listOf(Stroke(floatArrayOf(1f, 2f, 3f, 4f), 5, 6f))))); val o = ByteArrayOutputStream(); Backup.export(a, o); val b = repo(); Backup.import(b, o.toByteArray().inputStream(), tmp()); assertEquals("H", b.books[0].title); assertEquals(5, b.page(b.books[0].pages[0])!!.strokes[0].color); assertEquals("Bio", b.subjects[0].name) }
    @Test fun `fremde Datei wird abgelehnt`() { assertThrows(Exception::class.java) { Backup.import(repo(), zip(mapOf("a.txt" to "b")).inputStream(), tmp()) } }
    @Test fun `alles ist nach Neustart noch da`() { val a = repo(); val b = a.newBook("H", "", Paper.GRID); a.putCard(Card(frontText = "F")); val c = Repo(ApplicationProvider.getApplicationContext(), a.root); assertEquals(b, c.books[0]); assertEquals(a.pageTs(b.pages[0]), c.pageTs(b.pages[0])); assertEquals("F", c.cards[0].frontText) }
}
