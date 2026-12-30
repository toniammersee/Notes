package de.toniammersee.notes

import androidx.test.core.app.ApplicationProvider
import de.toniammersee.notes.core.*
import de.toniammersee.notes.data.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.Base64

/** Gegen den Firestore-Emulator mit den Regeln von Upcurve; läuft nur, wenn FIRESTORE=http://127.0.0.1:Port gesetzt ist. */
@RunWith(RobolectricTestRunner::class)
class FirestoreTest {
    private val host = System.getenv("FIRESTORE").orEmpty(); private val uid = "probe" + System.nanoTime()
    @Before fun an() = assumeTrue(host.isNotEmpty())
    private fun cloud(): Cloud {
        fun b(o: JSONObject) = Base64.getUrlEncoder().withoutPadding().encodeToString(o.toString().toByteArray())
        val now = System.currentTimeMillis() / 1000
        val jwt = b(JSONObject().put("alg", "none").put("typ", "JWT")) + "." + b(JSONObject().put("sub", uid).put("user_id", uid).put("iat", now).put("exp", now + 3600).put("aud", "gymapp-55e4e").put("iss", "https://securetoken.google.com/gymapp-55e4e").put("firebase", JSONObject().put("sign_in_provider", "password"))) + "."
        val p = Prefs(ApplicationProvider.getApplicationContext()); p.auth = JSONObject().put("uid", uid).put("id", jwt).put("refresh", "x").put("exp", Long.MAX_VALUE).toString(); return Cloud(p, host)
    }
    private fun repo() = Repo(ApplicationProvider.getApplicationContext(), File.createTempFile("repo", "").let { it.delete(); it })

    @Test fun `Abgleich zweier Geräte über echtes Firestore`() {
        val c = cloud(); val a = repo(); val b = repo(); val r = java.util.Random(1)
        val f = a.files.put(ByteArray(2_500_000).also { r.nextBytes(it) }, "png"); val pg = List(4) { Page(strokes = List(2000) { Stroke(FloatArray(400) { r.nextFloat() * 1000 }, 1, 2f) }) }
        a.newBook("Groß", "", Paper.GRID, pg + Page(images = listOf(ImageBox(f, 0f, 0f, 9f, 9f)))); Sync(a, c, uid).run(); Sync(b, c, uid).run()
        assertEquals(a.books, b.books); b.books[0].pages.take(4).forEach { assertEquals(2000, b.page(it)!!.strokes.size) }; assertArrayEquals(a.files.file(f).readBytes(), b.files.file(f).readBytes())
        Thread.sleep(5); a.putBook(a.books[0].let { it.copy(pages = it.pages.drop(1)) }); Sync(a, c, uid).run(); Sync(b, c, uid).run(); assertEquals(4, b.books[0].pages.size)
    }
    @Test fun `Vorbedingung und Hausaufgabe`() {
        val c = cloud(); c.commit(listOf(Write.Put("c_notes_x", mapOf("a" to "1"), "r1", ""))); val t = c.get("c_notes_x")!!.time
        c.commit(listOf(Write.Put("c_notes_x", mapOf("b" to "2"), "r2", t))); val e = assertThrows(CloudError::class.java) { c.commit(listOf(Write.Put("c_notes_x", mapOf("a" to "9"), "r3", t))) }; assertTrue(e.conflict); assertTrue(assertThrows(CloudError::class.java) { c.commit(listOf(Write.Put("c_notes_x", mapOf("a" to "9"), "r3", ""))) }.conflict)
        assertEquals(mapOf<String, Any>("a" to "1", "b" to "2"), c.get("c_notes_x")!!.r); c.commit(listOf(Write.Put("c_notes_x", mapOf("a" to null), "r4"))); assertEquals(setOf("b"), c.get("c_notes_x")!!.r.keys)
        val k = Planer.newTask("Mathe S. 12", java.time.LocalDate.of(2027, 1, 8)); val k2 = Planer.newTask("Bio", null); c.commit(listOf(Planer.write(k))); c.commit(listOf(Planer.write(k2))); assertEquals(setOf(k.id, k2.id), c.get("c_planer_tasks")!!.r.keys); assertEquals("Mathe S. 12", JSONObject(c.get("c_planer_tasks")!!.r[k.id] as String).getString("title")); assertNull(c.get("c_notes_fehlt"))
    }
}
