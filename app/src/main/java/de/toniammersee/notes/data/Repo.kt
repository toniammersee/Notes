package de.toniammersee.notes.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.exifinterface.media.ExifInterface
import de.toniammersee.notes.core.*
import de.toniammersee.notes.ink.Assets
import de.toniammersee.notes.ink.PageRenderer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.math.max

/** Schreibt erst in eine Nebendatei und benennt dann um: ein Absturz lässt nie eine halbe Datei zurück. */
fun File.writeSafe(b: ByteArray) {
    parentFile?.mkdirs()
    val t = File(parentFile, "$name.tmp")
    FileOutputStream(t).use { it.write(b); it.fd.sync() }
    if (!t.renameTo(this)) { t.copyTo(this, true); t.delete() }
}
fun File.writeSafe(s: String) = writeSafe(s.toByteArray())

/** Dateien (Bilder, PDF) heißen nach ihrem Inhalt. Gleiche Dateien liegen dadurch nur einmal vor und ändern sich nie. */
class FileStore(val dir: File) : Assets {
    init { dir.mkdirs() }
    private val mem = object : LruCache<String, Bitmap>(96 * 1024) { override fun sizeOf(k: String, v: Bitmap) = v.byteCount / 1024 }
    fun file(name: String) = File(dir, name)
    fun has(name: String) = file(name).exists()

    fun put(b: ByteArray, ext: String): String { val n = sha(b) + "." + ext; if (!has(n)) file(n).writeSafe(b); return n }
    fun put(b: Bitmap): String { val o = java.io.ByteArrayOutputStream(); val png = b.hasAlpha(); b.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 90, o); return put(o.toByteArray(), if (png) "png" else "jpg") }
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).take(16).joinToString("") { "%02x".format(it) }

    override fun image(file: String): Bitmap? = mem.get(file) ?: BitmapFactory.decodeFile(file(file).path)?.also { mem.put(file, it) }

    private class Pdf(val fd: ParcelFileDescriptor, val r: PdfRenderer)
    private val open = object : LinkedHashMap<String, Pdf>(4, .75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Pdf>): Boolean { if (size <= 3) return false; runCatching { e.value.r.close(); e.value.fd.close() }; return true }
    }
    private fun pdfOf(name: String): PdfRenderer? = open[name]?.r ?: runCatching {
        val fd = ParcelFileDescriptor.open(file(name), ParcelFileDescriptor.MODE_READ_ONLY)
        val r = try { PdfRenderer(fd) } catch (e: Throwable) { fd.close(); throw e }
        open[name] = Pdf(fd, r); r
    }.getOrNull()

    /** PdfRenderer kann nur eine Seite gleichzeitig, deshalb gesperrt. */
    override fun pdf(ref: PdfRef, widthPx: Int): Bitmap? {
        val w = (((widthPx + 255) / 256) * 256).coerceIn(256, 2048); val key = "${ref.file}#${ref.index}@$w"
        mem.get(key)?.let { return it }
        synchronized(open) {
            val r = pdfOf(ref.file) ?: return null; if (ref.index !in 0 until r.pageCount) return null
            val p = r.openPage(ref.index)
            try {
                val b = Bitmap.createBitmap(w, max(1, (w.toFloat() * p.height / p.width).toInt()), Bitmap.Config.ARGB_8888); b.eraseColor(-1)
                p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY); mem.put(key, b); return b
            } finally { p.close() }
        }
    }
    override fun pdfPart(ref: PdfRef, view: Box, scale: Float): Bitmap? {
        val key = "part${ref.file}#${ref.index}@$view*$scale"; mem.get(key)?.let { return it }
        val w = Math.round(view.w * scale); val h = Math.round(view.h * scale); if (w < 1 || h < 1) return null
        synchronized(open) {
            val r = pdfOf(ref.file) ?: return null; if (ref.index !in 0 until r.pageCount) return null
            val p = r.openPage(ref.index)
            try {
                val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); b.eraseColor(-1); val k = PAGE_W * scale / p.width
                p.render(b, null, Matrix().apply { setScale(k, k); postTranslate(-view.l * scale, -view.t * scale) }, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY); mem.put(key, b); return b
            } finally { p.close() }
        }
    }
    /** Seitenverhältnisse (Höhe/Breite) aller Seiten; null, wenn die Datei keine lesbare PDF ist. */
    fun pdfPages(name: String): List<Float>? = synchronized(open) { val r = pdfOf(name) ?: return null; (0 until r.pageCount).map { i -> r.openPage(i).let { val a = it.height.toFloat() / it.width; it.close(); a } } }
    fun trim() = mem.evictAll()
}

class Repo(val ctx: Context, root: File = File(ctx.filesDir, "notes")) {
    val root = root.apply { mkdirs() }
    val files = FileStore(File(root, "f"))
    private val pageDir = File(root, "p").apply { mkdirs() }
    val audioDir = File(root, "audio").apply { mkdirs() }
    private val thumbDir = File(ctx.cacheDir, "thumb").apply { mkdirs() }
    val grades = GradesRepository(File(root, "grades.json"))

    var books by mutableStateOf<List<Book>>(emptyList()); private set
    /** Mit gelöschten Einträgen (für den Abgleich); für die Anzeige [subjects] und [cards]. */
    var allSubjects by mutableStateOf<List<Subject>>(emptyList()); private set
    var allCards by mutableStateOf<List<Card>>(emptyList()); private set
    val subjects: List<Subject> get() = allSubjects.filter { !it.del }.sortedWith(compareBy({ it.order }, { it.name.lowercase() }))
    val cards: List<Card> get() = allCards.filter { !it.del }
    /** endgültig gelöschte Hefte: id -> Zeitpunkt */
    var gone: Map<String, Long> = emptyMap(); private set
    var onChange: () -> Unit = {}
    private val pageMem = object : LruCache<String, Page>(60) {}

    init { load() }

    private fun read(n: String): JSONObject? {
        val f = File(root, n); if (!f.exists()) return null
        return runCatching { JSONObject(f.readText()) }.getOrElse { f.copyTo(File(root, "$n.defekt"), true); null }
    }
    private fun load() {
        read("index.json")?.let { o ->
            books = o.optJSONArray("books")?.objs().orEmpty().mapNotNull { runCatching { book(it) }.getOrNull() }
            allSubjects = o.optJSONArray("subjects")?.objs().orEmpty().mapNotNull { runCatching { subject(it) }.getOrNull() }
            gone = o.optJSONObject("gone")?.let { g -> g.keys().asSequence().associateWith { g.optLong(it) } }.orEmpty()
        }
        read("cards.json")?.let { o -> allCards = o.optJSONArray("cards")?.objs().orEmpty().mapNotNull { runCatching { card(it) }.getOrNull() } }
    }
    @Synchronized private fun saveIndex() = File(root, "index.json").writeSafe(JSONObject().put("books", JSONArray(books.map { it.json() })).put("subjects", JSONArray(allSubjects.map { it.json() })).put("gone", JSONObject(gone)).toString())
    @Synchronized private fun saveCards() = File(root, "cards.json").writeSafe(JSONObject().put("cards", JSONArray(allCards.map { it.json() })).toString())

    private fun stamp(old: Long?) = max(System.currentTimeMillis(), (old ?: 0) + 1)
    fun book(id: String) = books.firstOrNull { it.id == id }
    fun subject(id: String) = allSubjects.firstOrNull { it.id == id && !it.del }

    /** Ändert den Kopf eines Hefts. [touch] = auch als „zuletzt bearbeitet“ zählen. */
    @Synchronized fun putBook(b: Book, touch: Boolean = false) {
        val now = stamp(book(b.id)?.ts); val n = b.copy(ts = now, edited = if (touch) now else b.edited)
        books = if (books.any { it.id == b.id }) books.map { if (it.id == b.id) n else it } else books + n
        saveIndex(); onChange()
    }
    @Synchronized fun putSubject(s: Subject) { val n = s.copy(ts = stamp(allSubjects.firstOrNull { it.id == s.id }?.ts)); allSubjects = allSubjects.filter { it.id != s.id } + n; saveIndex(); onChange() }
    @Synchronized fun putCard(c: Card) { val n = c.copy(ts = stamp(allCards.firstOrNull { it.id == c.id }?.ts)); allCards = allCards.filter { it.id != c.id } + n; saveCards(); onChange() }
    @Synchronized fun putCards(l: List<Card>) { val ids = l.map { it.id }.toSet(); allCards = allCards.filter { it.id !in ids } + l.map { it.copy(ts = stamp(it.ts)) }; saveCards(); onChange() }

    fun newBook(title: String, subject: String, paper: Paper, pages: List<Page> = listOf(Page(paper = paper))): Book {
        pages.forEach { savePage(it) }
        val b = Book(title = title, subject = subject, paper = paper, pages = pages.map { it.id }); putBook(b, true); return book(b.id)!!
    }
    @Synchronized fun deleteBook(id: String) {
        val b = book(id) ?: return
        b.pages.forEach { pageFile(it).delete(); pageMem.remove(it); stamps.remove(it) }; File(audioDir, id).deleteRecursively()
        books = books.filter { it.id != id }; gone = gone + (id to System.currentTimeMillis()); saveIndex(); onChange()
    }

    fun pageFile(id: String) = File(pageDir, "$id.npp")
    fun page(id: String): Page? = pageMem.get(id) ?: runCatching { Codec.decode(pageFile(id).readBytes()) }.getOrNull()?.also { pageMem.put(id, it) }
    private val stamps = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** Zeitstempel der gespeicherten Seite, 0 = nicht vorhanden */
    fun pageTs(id: String): Long = stamps.getOrPut(id) { runCatching { pageFile(id).inputStream().use { i -> val b = ByteArray(12); java.io.DataInputStream(i).readFully(b); Codec.stamp(b) } }.getOrDefault(0L) }
    fun savePage(p: Page): Page { val n = p.copy(ts = stamp(p.ts)); pageFile(n.id).writeSafe(Codec.encode(n)); stamps[n.id] = n.ts; pageMem.put(n.id, n); onChange(); return n }

    /* Übernahme aus dem Konto: Zeitstempel bleiben, kein onChange */
    fun rawPage(b: ByteArray): Page { val p = Codec.decode(b); pageFile(p.id).writeSafe(b); stamps[p.id] = p.ts; pageMem.put(p.id, p); return p }
    @Synchronized fun rawBooks(l: List<Book>, g: Map<String, Long>) { books = l; gone = g; saveIndex() }
    @Synchronized fun rawSubjects(l: List<Subject>) { allSubjects = l; saveIndex() }
    @Synchronized fun rawCards(l: List<Card>) { allCards = l; saveCards() }

    private val thumbs = object : LruCache<String, Bitmap>(64 * 1024) { override fun sizeOf(k: String, v: Bitmap) = v.byteCount / 1024 }
    private val thumbDraw = PageRenderer(files)
    fun thumbNow(p: String, ts: Long, dark: Boolean): Bitmap? = thumbs.get("$p-$ts-$dark")
    /** Kleine Vorschau; im Hintergrund aufrufen. */
    fun thumb(p: Page, dark: Boolean): Bitmap {
        val k = "${p.id}-${p.ts}-$dark"; thumbs.get(k)?.let { return it }
        val f = File(thumbDir, "$k-b.jpg")
        val b = (if (f.exists()) BitmapFactory.decodeFile(f.path) else null) ?: synchronized(thumbDraw) { thumbDraw.bitmap(p, dark, 560) }.also { b ->
            thumbDir.listFiles { x -> x.name.startsWith(p.id + "-") && (x.name.endsWith("-$dark-b.jpg") || x.name.endsWith("-$dark.jpg")) }?.forEach { it.delete() }
            runCatching { f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 85, it) } }
        }
        thumbs.put(k, b); return b
    }

    // ---------------------------------------------------------------- Importieren
    fun nameOf(uri: Uri): String = (runCatching { ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: uri.lastPathSegment ?: "Dokument").substringAfterLast('/')

    /** Jede PDF-Seite wird eine beschreibbare Seite; die PDF bleibt als Original erhalten. */
    fun pdfPages(uri: Uri): List<Page> {
        val b = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw Exception("Die Datei lässt sich nicht öffnen.")
        return pdfPages(b)
    }
    fun pdfPages(b: ByteArray): List<Page> {
        val f = files.put(b, "pdf")
        val a = files.pdfPages(f)?.takeIf { it.isNotEmpty() } ?: run { files.file(f).delete(); throw Exception("Das ist keine lesbare PDF. Mit Passwort geschützte Dateien gehen nicht.") }
        return a.mapIndexed { i, r -> Page(h = PAGE_W * r, paper = Paper.BLANK, pdf = PdfRef(f, i)) }
    }
    /** Lädt ein Bild richtig gedreht und verkleinert auf höchstens [maxPx]. */
    fun bitmapOf(uri: Uri, maxPx: Int = 2400): Bitmap? = runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.let { bitmapOf(it, maxPx) } }.getOrNull()
    fun bitmapOf(b: ByteArray, maxPx: Int = 2400): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(b, 0, b.size, o); if (o.outWidth <= 0) return null
        var s = 1; while (max(o.outWidth, o.outHeight) / s > maxPx) s *= 2
        val bmp = BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = s }) ?: return null
        val deg = runCatching { ExifInterface(b.inputStream()).rotationDegrees }.getOrDefault(0); if (deg == 0) return bmp
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(deg.toFloat()) }, true)
    }
    fun place(b: Bitmap, pageH: Float, part: Float = .6f): ImageBox { val k = minOf(PAGE_W * part / b.width, pageH * part / b.height); val w = b.width * k; val h = b.height * k; return ImageBox(files.put(b), (PAGE_W - w) / 2, (pageH - h) / 2, w, h) }

    /** Dateien, auf die nichts mehr verweist, entfernen. Gibt die benutzten zurück; null, wenn etwas unlesbar ist. */
    fun cleanFiles(): Set<String>? {
        val used = HashSet<String>(); val ids = HashSet<String>()
        for (b in books) for (id in b.pages) { ids += id; if (!pageFile(id).exists()) continue; val p = runCatching { Codec.decode(pageFile(id).readBytes()) }.getOrNull() ?: return null; p.images.forEach { used += it.file }; p.pdf?.let { used += it.file } }
        cards.forEach { used += it.front; used += it.back }
        val old = System.currentTimeMillis() - 7 * 864e5
        files.dir.listFiles()?.forEach { if (it.name !in used && it.lastModified() < old) it.delete() }
        pageDir.listFiles()?.forEach { if (it.nameWithoutExtension !in ids && it.lastModified() < old) it.delete() }
        return used
    }
}
