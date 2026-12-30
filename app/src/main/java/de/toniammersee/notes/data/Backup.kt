package de.toniammersee.notes.data

import de.toniammersee.notes.core.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Sicherung als ZIP und Übernahme, auch aus der alten Notes-App (0.x). Vorhandenes wird nie überschrieben. */
object Backup {
    class Result(val books: Int, val pages: Int, val cards: Int, val old: Boolean, val skipped: Int) {
        override fun toString(): String {
            if (books + cards == 0 && skipped == 0) return "In der Datei waren keine neuen Hefte."
            return buildString { append(if (books == 1) "1 Heft" else "$books Hefte"); append(if (pages == 1) " mit 1 Seite" else " mit $pages Seiten"); if (cards > 0) append(" und $cards Karteikarten"); append(" übernommen."); if (skipped > 0) append(" $skipped beschädigte Hefte wurden ausgelassen.") }
        }
    }

    fun export(repo: Repo, out: OutputStream) = ZipOutputStream(out.buffered()).use { z ->
        fun add(n: String, f: File) { if (f.exists()) { z.putNextEntry(ZipEntry(n)); f.inputStream().use { it.copyTo(z) }; z.closeEntry() } }
        z.putNextEntry(ZipEntry("notes.json")); z.write(JSONObject().put("app", "notes").put("v", 1).put("at", System.currentTimeMillis()).toString().toByteArray()); z.closeEntry()
        listOf("index.json", "cards.json", "grades.json").forEach { add(it, File(repo.root, it)) }
        listOf("p", "f").forEach { d -> File(repo.root, d).listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") }?.forEach { add("$d/${it.name}", it) } }
        repo.audioDir.walkTopDown().filter { it.isFile }.forEach { add("audio/" + it.relativeTo(repo.audioDir).invariantSeparatorsPath, it) }
    }

    /** [tmp] ist ein eigener leerer Ordner; er wird danach gelöscht. */
    fun import(repo: Repo, ins: InputStream, tmp: File): Result {
        tmp.deleteRecursively(); tmp.mkdirs()
        try {
            val base = tmp.canonicalPath + File.separator
            ZipInputStream(ins.buffered()).use { z -> while (true) { val e = z.nextEntry ?: break; if (e.isDirectory) continue; val f = File(tmp, e.name); if (!f.canonicalPath.startsWith(base)) continue; f.parentFile?.mkdirs(); f.outputStream().use { z.copyTo(it) } } }
            return when { File(tmp, "notes.json").exists() -> own(repo, tmp); File(tmp, "notebooks").isDirectory -> old(repo, tmp); else -> throw Exception("Das ist keine Sicherung von Notes.") }
        } finally { tmp.deleteRecursively() }
    }

    private fun own(repo: Repo, d: File): Result {
        val o = JSONObject(File(d, "index.json").readText()); var n = 0; var pn = 0; var bad = 0
        o.optJSONArray("subjects")?.objs()?.map { subject(it) }?.filter { s -> !s.del && repo.subject(s.id) == null }?.forEach { repo.putSubject(it) }
        File(d, "f").listFiles()?.forEach { if (!repo.files.has(it.name)) it.copyTo(repo.files.file(it.name)) }
        o.optJSONArray("books")?.objs()?.map { book(it) }?.forEach { b ->
            if (repo.book(b.id) != null) return@forEach
            val pages = b.pages.mapNotNull { id -> runCatching { Codec.decode(File(d, "p/$id.npp").readBytes()) }.getOrNull() }
            if (pages.isEmpty()) { bad++; return@forEach }
            pages.forEach { repo.savePage(it) }; repo.putBook(b.copy(pages = pages.map { it.id })); n++; pn += pages.size
            File(d, "audio/${b.id}").takeIf { it.isDirectory }?.copyRecursively(File(repo.audioDir, b.id), true)
        }
        var c = 0; File(d, "cards.json").takeIf { it.exists() }?.let { f -> val have = repo.allCards.map { it.id }.toSet(); val l = JSONObject(f.readText()).optJSONArray("cards")?.objs().orEmpty().map { card(it) }.filter { !it.del && it.id !in have }; repo.putCards(l); c = l.size }
        File(d, "grades.json").takeIf { it.exists() && !File(repo.root, "grades.json").exists() }?.copyTo(File(repo.root, "grades.json"))
        return Result(n, pn, c, false, bad)
    }

    private fun clean(id: String) = "alt" + id.filter { it.isLetterOrDigit() }.take(32)

    /** Format der alten App: ein JSON je Heft, Bilder daneben, Fächer mit Farbe. */
    private fun old(repo: Repo, d: File): Result {
        val images = HashMap<String, String>()
        File(d, "images").listFiles()?.forEach { images[it.name] = repo.files.put(it.readBytes(), it.extension.lowercase().ifEmpty { "jpg" }) }
        // Fächer: gleichnamige zusammenlegen
        val subj = HashMap<String, String>()
        File(d, "subjects.json").takeIf { it.exists() }?.let { f -> JSONArray(f.readText()).objs().forEach { o -> val name = o.optString("name"); val have = repo.subjects.firstOrNull { it.name.equals(name, true) }; val s = have ?: Subject(clean(o.getString("id")), name, o.optInt("color")).also { repo.putSubject(it) }; subj[o.getString("id")] = s.id } }
        var n = 0; var pn = 0; var bad = 0
        File(d, "notebooks").listFiles { f -> f.extension == "json" }?.forEach { f ->
            runCatching {
                val o = JSONObject(f.readText()); val id = clean(o.getString("id")); if (repo.book(id) != null) return@forEach
                val paper = enumOr(o.optString("paper"), Paper.BLANK); val time = o.optLong("modified")
                val pages = o.getJSONArray("pages").objs().mapIndexed { i, p -> oldPage(p, id + "s" + i, paper, images) }.ifEmpty { listOf(Page(paper = paper)) }
                pages.forEach { repo.savePage(it) }
                repo.putBook(Book(id, o.optString("title").ifBlank { "Ohne Titel" }, subj[o.optString("subject")] ?: "", paper, pages.map { it.id }, o.optBoolean("fav"), if (o.optBoolean("trashed")) System.currentTimeMillis() else 0L, time)); n++; pn += pages.size
            }.onFailure { bad++ }
        }
        var c = 0
        File(d, "cards.json").takeIf { it.exists() }?.let { f -> runCatching {
            val have = repo.allCards.map { it.id }.toSet()
            val l = JSONArray(f.readText()).objs().map { Card(clean(it.getString("id")), images[it.optString("front")] ?: "", "", "", it.optString("back"), subj[it.optString("subject")] ?: "", it.optInt("box"), it.optLong("due")) }.filter { it.id !in have && it.front.isNotEmpty() }
            repo.putCards(l); c = l.size
        } }
        File(d, "grades.json").takeIf { it.exists() && !File(repo.root, "grades.json").exists() }?.copyTo(File(repo.root, "grades.json"))
        return Result(n, pn, c, true, bad)
    }

    private fun oldPage(p: JSONObject, id: String, paper: Paper, images: Map<String, String>) = Page(
        id = id, paper = paper, title = p.optString("title"), mark = p.optBoolean("bm"), ocr = p.optString("ocr"),
        strokes = p.getJSONArray("strokes").objs().mapNotNull { s ->
            val a = s.getJSONArray("p"); if (a.length() < 2) return@mapNotNull null
            val xy = FloatArray(a.length() / 2 * 2) { a.getDouble(it).toFloat() }; val q = s.optJSONArray("pr")?.takeIf { it.length() == xy.size / 2 }
            Stroke(xy, s.getInt("c"), s.getDouble("w").toFloat(), enumOr(s.optString("k"), PenKind.FINELINER), q?.let { r -> FloatArray(r.length()) { r.getDouble(it).toFloat() } }, s.optInt("d"))
        },
        texts = Codec.texts(p.optJSONArray("texts")),
        images = Codec.images(p.optJSONArray("images")).mapNotNull { i -> images[i.file]?.let { i.copy(file = it) } },
    )
}
