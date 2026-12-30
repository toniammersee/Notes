package de.toniammersee.notes.ink

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.toniammersee.notes.core.*
import de.toniammersee.notes.data.Repo
import de.toniammersee.notes.data.Sync
import java.util.Collections
import java.util.IdentityHashMap

/** Auswahl auf einer Seite */
class Sel(val page: String, val strokes: List<Stroke> = emptyList(), val texts: List<TextBox> = emptyList(), val images: List<ImageBox> = emptyList()) {
    val empty get() = strokes.isEmpty() && texts.isEmpty() && images.isEmpty()
    val box: Box by lazy {
        val l = strokes.map { it.box.grow(it.width / 2) } + texts.map { TextRender.box(it) } + images.map { imageBox(it) }
        l.reduceOrNull { a, b -> a or b } ?: Box(0f, 0f, 0f, 0f)
    }
    fun moved(f: Xf, to: String = page) = Sel(to, strokes.map { it.transformed(f) }, texts.map { it.transformed(f) }, images.map { it.transformed(f) })
    companion object {
        fun imageBox(i: ImageBox): Box {
            if (i.rot == 0f) return Box(i.x, i.y, i.x + i.w, i.y + i.h)
            val f = Xf(i.x + i.w / 2, i.y + i.h / 2, angle = i.rot * Math.PI.toFloat() / 180)
            val c = listOf(i.x to i.y, i.x + i.w to i.y, i.x to i.y + i.h, i.x + i.w to i.y + i.h).map { f.x(it.first, it.second) to f.y(it.first, it.second) }
            return Box(c.minOf { it.first }, c.minOf { it.second }, c.maxOf { it.first }, c.maxOf { it.second })
        }
    }
}

/** Ein geöffnetes Heft: Seiten, Auswahl, Rückgängig und Speichern. Nur auf dem Hauptthread benutzen. */
class EditorState(val repo: Repo, val bookId: String, start: List<Page>) {
    var pages by mutableStateOf(start); private set
    var sel by mutableStateOf<Sel?>(null)
    var undoN by mutableIntStateOf(0); private set
    var redoN by mutableIntStateOf(0); private set
    private val undo = ArrayDeque<List<Page>>()
    private val redo = ArrayDeque<List<Page>>()
    private val saved = HashMap<String, Page>().apply { start.forEach { put(it.id, it) } }
    private val seen = HashMap<String, Long>().apply { start.forEach { put(it.id, repo.pageTs(it.id)) } }
    private var savedIds = start.map { it.id }
    /** Stand vor einer laufenden Geste (Radieren, Verschieben) */
    private var before: List<Page>? = null
    private val h = Handler(Looper.getMainLooper())
    private val saver = Runnable { save() }
    /** Ansichten, die nach jeder Änderung neu zeichnen */
    val views = LinkedHashSet<() -> Unit>()
    private fun onPages() = views.forEach { it() }

    fun index(id: String) = pages.indexOfFirst { it.id == id }
    fun page(id: String) = pages.firstOrNull { it.id == id }

    private fun set(l: List<Page>) { pages = l; onPages(); h.removeCallbacks(saver); h.postDelayed(saver, 800) }
    private fun push(l: List<Page>) { undo.addLast(l); while (undo.size > 100) undo.removeFirst(); redo.clear(); counts() }
    private fun counts() { undoN = undo.size; redoN = redo.size }

    fun commit(l: List<Page>) { if (l === pages) return; push(before ?: pages); before = null; set(l) }
    fun edit(id: String, f: (Page) -> Page) { val i = index(id); if (i < 0) return; val n = f(pages[i]); if (n !== pages[i]) commit(pages.toMutableList().also { it[i] = n }) }

    /** Zwischenstand einer Geste, noch ohne Rückgängig-Schritt */
    fun live(id: String, f: (Page) -> Page) { val i = index(id); if (i < 0) return; val n = f(pages[i]); if (n === pages[i]) return; if (before == null) before = pages; set(pages.toMutableList().also { it[i] = n }) }
    fun endLive() { val b = before ?: return; before = null; if (b !== pages) push(b) }
    fun cancelLive() { val b = before ?: return; before = null; set(b) }

    fun undo() { cancelLive(); val l = undo.removeLastOrNull() ?: return; redo.addLast(pages); sel = null; set(l); counts() }
    fun redo() { cancelLive(); val l = redo.removeLastOrNull() ?: return; undo.addLast(pages); sel = null; set(l); counts() }

    // ---------------------------------------------------------------- Auswahl
    private fun ids(l: List<Stroke>): MutableSet<Stroke> = Collections.newSetFromMap(IdentityHashMap<Stroke, Boolean>()).also { it.addAll(l) }
    fun without(p: Page, s: Sel): Page { val k = ids(s.strokes); return p.copy(strokes = p.strokes.filter { it !in k }, texts = p.texts - s.texts.toSet(), images = p.images - s.images.toSet()) }
    fun with(p: Page, s: Sel) = p.copy(strokes = p.strokes + s.strokes, texts = p.texts + s.texts, images = p.images + s.images)

    /** Ersetzt die Auswahl durch [n]; auch auf einer anderen Seite. Reihenfolge der Striche bleibt, wenn nur ihr Aussehen wechselt. */
    fun replace(o: Sel, n: Sel) {
        val l = pages.map { p ->
            if (p.id == o.page && o.page == n.page && o.strokes.size == n.strokes.size) {
                val m = IdentityHashMap<Stroke, Stroke>(); o.strokes.forEachIndexed { i, s -> m[s] = n.strokes[i] }
                p.copy(strokes = p.strokes.map { m[it] ?: it }, texts = p.texts - o.texts.toSet() + n.texts, images = p.images - o.images.toSet() + n.images)
            } else { var q = p; if (p.id == o.page) q = without(q, o); if (p.id == n.page) q = with(q, n); q }
        }
        commit(l); sel = n.takeIf { !it.empty }
    }
    fun delete() { val s = sel ?: return; sel = null; edit(s.page) { without(it, s) } }
    fun add(n: Sel, select: Boolean = true) { edit(n.page) { with(it, n) }; if (select) sel = n }
    fun duplicate() { val s = sel ?: return; add(s.moved(Xf(0f, 0f, 30f, 30f))) }
    fun recolor(c: Int) { val s = sel ?: return; replace(s, Sel(s.page, s.strokes.map { it.with(color = c) }, s.texts.map { it.copy(color = c) }, s.images)) }

    // ---------------------------------------------------------------- Seiten
    fun addPages(at: Int, l: List<Page>) { sel = null; commit(pages.toMutableList().also { it.addAll(at.coerceIn(0, it.size), l) }) }
    fun removePages(ids: Set<String>) { sel = null; val l = pages.filter { it.id !in ids }; commit(l.ifEmpty { listOf(Page(paper = pages.first().paper)) }) }
    fun move(from: Int, to: Int) { if (from == to || from !in pages.indices || to !in pages.indices) return; commit(pages.toMutableList().also { it.add(to, it.removeAt(from)) }) }
    fun copyPage(id: String) { val i = index(id); if (i >= 0) addPages(i + 1, listOf(pages[i].copy(id = newId(), ts = 0, ocrFor = 0, mark = false))) }

    // ---------------------------------------------------------------- Speichern
    fun save() {
        h.removeCallbacks(saver); absorb(); val own = pages.map { it.id }; var ch = false; val b = repo.book(bookId) ?: return
        // Seiten, die hier (noch) nicht geladen sind, etwa weil sie gerade aus dem Konto kommen, bleiben im Heft
        val ids = Sync.mergeOrder(own, b.pages, savedIds.toSet())
        pages.forEach { p -> if (saved[p.id] !== p || seen[p.id] == null) { seen[p.id] = repo.savePage(p).ts; saved[p.id] = p; ch = true } }
        if (ch || ids != b.pages) repo.putBook(b.copy(pages = ids), true)
        savedIds = own
    }

    /** Übernimmt, was der Abgleich inzwischen geändert hat. Eigene ungespeicherte Änderungen an derselben Seite bleiben als zweite Seite erhalten. */
    private fun absorb() {
        var l = pages
        pages.forEach { p ->
            val s = seen[p.id] ?: return@forEach; val t = repo.pageTs(p.id); if (t == s || t == 0L) return@forEach
            val theirs = repo.page(p.id) ?: return@forEach
            val own = if (saved[p.id] !== p) p.copy(id = newId(), title = "Zweite Fassung") else null
            seen[p.id] = t; saved[p.id] = theirs; l = l.flatMap { if (it.id == p.id) listOfNotNull(theirs, own) else listOf(it) }
        }
        if (l !== pages) { undo.clear(); redo.clear(); counts(); before = null; sel = null; pages = l; onPages() }
    }
    fun reload() {
        absorb(); val b = repo.book(bookId) ?: return; val mine = pages.map { it.id }
        if (b.pages.all { it in mine } && mine.all { it in b.pages || it !in savedIds } && b.pages.filter { it in mine } == mine.filter { it in b.pages }) return
        val m = pages.associateBy { it.id }
        val l = Sync.mergeOrder(b.pages, mine, savedIds.toSet()).mapNotNull { id -> m[id] ?: repo.page(id)?.also { saved[id] = it; seen[id] = repo.pageTs(id) } }
        if (l.map { it.id } == mine) return
        if (l.isNotEmpty()) { savedIds = l.map { it.id }.filter { it in b.pages }; undo.clear(); redo.clear(); counts(); sel = null; set(l) }
    }
}
