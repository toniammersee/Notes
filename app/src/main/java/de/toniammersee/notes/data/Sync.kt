package de.toniammersee.notes.data

import de.toniammersee.notes.core.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Gleicht Hefte seitenweise mit dem Konto ab. Dokumente (alle unter users/{uid}/gt):
 *  c_notes_idx        b_<Heft> = "Revision|Bytes", g_<Heft> = gelöscht am, f_<Datei> = "Bytes|Teile|Zeit", core/cards = Revision
 *  c_notes_core       s_<Fach> = JSON, grades = JSON
 *  c_notes_cards      <Karte> = JSON
 *  c_notes_b_<Heft>   m = Kopf als JSON, p_<Seite> = "Zeitstempel|Teile|Bytes"
 *  c_notes_p_<Seite>_<i>, c_notes_f_<Datei>_<i>   Inhalt in Teilen unter 1 MB
 *
 * Es gewinnt der neuere Stand. Wurde dieselbe Seite auf zwei Geräten geändert, bleiben beide erhalten.
 */
class Sync(private val repo: Repo, private val store: Store, private val uid: String, private val gradesTs: () -> Long = { 0 }, private val setGradesTs: (Long) -> Unit = {}) {
    private class B(var rev: String = "", var ts: Long = 0, val pages: HashMap<String, Long> = HashMap(), val size: HashMap<String, Long> = HashMap())
    private val file = File(repo.root, "sync.json")
    private val known = HashMap<String, B>()
    private val recs = HashMap<String, Long>()
    private var revs = HashMap<String, String>()
    private val want = LinkedHashSet<String>()
    /** Anzeige: was gerade läuft */
    var progress: (String) -> Unit = {}
    /** Dateien, die nicht ins Konto passen */
    var tooBig = 0; private set
    var full = false; private set
    var changed = false; private set
    var used = 0L; private set

    init {
        runCatching { JSONObject(file.readText()) }.getOrNull()?.takeIf { it.optString("uid") == uid }?.let { o ->
            o.optJSONObject("b")?.let { b -> b.keys().forEach { id -> val x = b.getJSONObject(id); known[id] = B(x.optString("rev"), x.optLong("ts")).apply { x.optJSONObject("p")?.let { p -> p.keys().forEach { k -> pages[k] = p.getLong(k) } }; x.optJSONObject("s")?.let { p -> p.keys().forEach { k -> size[k] = p.getLong(k) } } } } }
            o.optJSONObject("r")?.let { r -> r.keys().forEach { recs[it] = r.getLong(it) } }
            o.optJSONObject("v")?.let { r -> r.keys().forEach { revs[it] = r.getString(it) } }
            o.optJSONArray("w")?.strs()?.let { want += it }
        }
    }
    private fun save() = file.writeSafe(JSONObject().put("uid", uid).put("b", JSONObject().apply { known.forEach { (k, v) -> put(k, JSONObject().put("rev", v.rev).put("ts", v.ts).put("p", JSONObject(v.pages as Map<*, *>)).put("s", JSONObject(v.size as Map<*, *>))) } }).put("r", JSONObject(recs as Map<*, *>)).put("v", JSONObject(revs as Map<*, *>)).put("w", JSONArray(want.toList())).toString())

    private fun rev() = System.currentTimeMillis().toString(36) + newId().take(4)
    private fun fdoc(n: String) = n.replace('.', '_')
    private fun str(d: Doc?, k: String) = d?.r?.get(k) as? String

    fun run() {
        changed = false; tooBig = 0; full = false
        val idx = store.get(IDX)
        used = idx?.r.orEmpty().entries.sumOf { (k, v) -> val p = (v as? String)?.split("|").orEmpty(); when { k.startsWith("f_") -> p[0].toLongOrNull() ?: 0; k.startsWith("b_") -> p.getOrNull(1)?.toLongOrNull() ?: 0; else -> 0L } }
        try {
            core(idx); cards(idx); gone(idx)
            val ids = LinkedHashSet<String>()
            idx?.r?.keys?.filter { it.startsWith("b_") }?.forEach { ids += it.drop(2) }
            repo.books.sortedByDescending { it.edited }.forEach { ids += it.id }
            ids.filter { it !in repo.gone }.forEach { id ->
                // Hat ein anderes Gerät gleichzeitig geschrieben: mit frischem Stand noch einmal
                try { bookSync(id, idx) } catch (e: CloudError) { if (!e.conflict) throw e; bookSync(id, store.get(IDX)) }
            }
            fetchFiles()
        } finally { save() }
    }

    // ------------------------------------------------ Fächer, Noten, Karten: je Eintrag gewinnt der neuere
    private fun <T> records(doc: String, key: String, idx: Doc?, local: Map<String, T>, ts: (T) -> Long, json: (T) -> JSONObject, parse: (JSONObject) -> T, apply: (Map<String, T>) -> Unit) {
        val rr = str(idx, key).orEmpty(); val dirty = local.any { (k, v) -> recs["$key/$k"] != ts(v) }
        if (rr == revs[key].orEmpty() && !dirty) return
        val remote = store.get(doc)?.r.orEmpty().mapNotNull { (k, v) -> runCatching { k to parse(JSONObject(v as String)) }.getOrNull() }.toMap()
        val take = remote.filter { (k, v) -> ts(v) > (local[k]?.let(ts) ?: -1) }; val push = local.filter { (k, v) -> ts(v) > (remote[k]?.let(ts) ?: -1) }
        if (take.isNotEmpty()) { apply(take); changed = true }
        var r = rr
        if (push.isNotEmpty()) { r = rev(); push.entries.chunked(400).forEach { c -> store.commit(listOf(Write.Put(doc, c.associate { it.key to json(it.value).toString() }, r), Write.Put(IDX, mapOf(key to r), r))) } }
        revs[key] = r; (local + take).forEach { (k, v) -> recs["$key/$k"] = ts(v) }
    }
    private fun core(idx: Doc?) {
        class R(val s: Subject?, val g: JSONObject?, val ts: Long)
        val gf = File(repo.root, "grades.json"); val local = HashMap<String, R>()
        repo.allSubjects.forEach { local["s_" + it.id] = R(it, null, it.ts) }
        if (gf.exists() && gradesTs() > 0) runCatching { local["grades"] = R(null, JSONObject(gf.readText()), gradesTs()) }
        records("c_notes_core", "core", idx, local, { it.ts }, { r -> r.s?.json() ?: JSONObject().put("g", r.g).put("ts", r.ts) }, { o -> if (o.has("g")) R(null, o.getJSONObject("g"), o.getLong("ts")) else subject(o).let { R(it, null, it.ts) } }) { m ->
            val s = m.values.mapNotNull { it.s }; if (s.isNotEmpty()) { val i = s.map { it.id }.toSet(); repo.rawSubjects(repo.allSubjects.filter { it.id !in i } + s) }
            m["grades"]?.let { gf.writeSafe(it.g.toString()); setGradesTs(it.ts) }
        }
    }
    private fun cards(idx: Doc?) = records("c_notes_cards", "cards", idx, repo.allCards.associateBy { it.id }, { it.ts }, { it.json() }, { card(it) }) { m ->
        repo.rawCards(repo.allCards.filter { it.id !in m } + m.values); m.values.forEach { if (!it.del) { need(it.front); need(it.back) } }
    }.also { repo.cards.forEach { c -> listOf(c.front, c.back).forEach { if (it.isNotEmpty() && repo.files.has(it)) upload(it, idx) } } }

    private fun gone(idx: Doc?) {
        val remote = idx?.r.orEmpty().filterKeys { it.startsWith("g_") }.map { (k, v) -> k.drop(2) to ((v as? String)?.toLongOrNull() ?: 0L) }.toMap()
        val inn = remote.filterKeys { it !in repo.gone }
        if (inn.isNotEmpty()) { repo.books.filter { it.id in inn }.forEach { b -> b.pages.forEach { repo.pageFile(it).delete() }; File(repo.audioDir, b.id).deleteRecursively() }; repo.rawBooks(repo.books.filter { it.id !in inn }, repo.gone + inn); changed = true; inn.keys.forEach { known.remove(it) } }
        repo.gone.filterKeys { it !in remote }.forEach { (id, t) ->
            val d = store.get("c_notes_b_$id"); val r = rev()
            // Erst die Löschung festhalten, dann aufräumen
            store.commit(listOf(Write.Put(IDX, mapOf("g_$id" to t.toString(), "b_$id" to null), r), Write.Del("c_notes_b_$id")))
            d?.r.orEmpty().filterKeys { it.startsWith("p_") }.flatMap { (k, v) -> (0 until parts(v)).map { Write.Del("c_notes_p_${k.drop(2)}_$it") } }.chunked(300).forEach { store.commit(it) }
            known.remove(id)
        }
    }
    private fun parts(v: Any) = (v as? String)?.split("|")?.getOrNull(1)?.toIntOrNull() ?: 0
    private fun time(v: Any?) = (v as? String)?.substringBefore('|')?.toLongOrNull() ?: 0L

    // ------------------------------------------------ Hefte
    private fun bookSync(id: String, idx: Doc?) {
        val k = known[id] ?: B(); var loc = repo.book(id); val rrev = str(idx, "b_$id")?.substringBefore('|').orEmpty()
        fun dirty() = loc != null && (loc!!.ts != k.ts || loc!!.pages.any { repo.pageTs(it) != (k.pages[it] ?: 0L) })
        if (rrev == k.rev && !dirty()) return
        val d = store.get("c_notes_b_$id"); val rem = str(d, "m")?.let { book(JSONObject(it)) }
        if (d != null && rem == null) return
        progress(loc?.title ?: rem?.title ?: "")
        val rp = d?.r.orEmpty().filterKeys { it.startsWith("p_") }.mapKeys { it.key.drop(2) }

        // Kopf zusammenführen
        var head = when {
            loc == null -> rem ?: return
            rem == null || rem.ts == loc!!.ts || rem.ts == k.ts -> loc!!
            loc!!.ts == k.ts -> rem
            else -> { val (a, b) = if (rem.ts > loc!!.ts) rem to loc!! else loc!! to rem; a.copy(pages = mergeOrder(a.pages, b.pages, k.pages.keys)) }
        }
        val order = head.pages.toMutableList(); val push = LinkedHashMap<String, ByteArray>()
        for (pid in head.pages) {
            val lt = repo.pageTs(pid); val rt = time(rp[pid]); val base = k.pages[pid] ?: 0L
            when {
                lt == rt -> {}
                rt == 0L || (rt == base && lt != 0L) -> push[pid] = repo.pageFile(pid).readBytes()
                lt == 0L || lt == base -> pull(pid, rt, parts(rp[pid]!!))
                else -> { // beide geändert: fremde Fassung an ihren Platz, eigene als Kopie dahinter
                    val mine = repo.page(pid); val theirs = fetch(pid, rt, parts(rp[pid]!!))
                    if (theirs != null) {
                        val same = mine != null && Codec.encode(mine.copy(ts = 0, ocr = "", ocrFor = 0)).contentEquals(Codec.encode(Codec.decode(theirs).copy(ts = 0, ocr = "", ocrFor = 0)))
                        if (mine != null && !same) { val c = mine.copy(id = newId(), title = "Zweite Fassung" + if (mine.title.isEmpty()) "" else " " + mine.title); val b = Codec.encode(c); repo.rawPage(b); order.add(order.indexOf(pid) + 1, c.id); push[c.id] = b }
                        repo.rawPage(theirs).also { need(it) }; changed = true
                    }
                }
            }
        }
        if (order != head.pages) head = head.copy(pages = order, ts = maxOf(System.currentTimeMillis(), head.ts + 1))
        if (loc == null || head != loc) { val cur = repo.book(id); if (cur != loc) throw CloudError("Während des Abgleichs geändert.", conflict = true); repo.rawBooks(repo.books.filter { it.id != id } + head, repo.gone); loc = head; changed = true }

        // Hochladen: erst Dateien, dann Seiten, jede Seite zusammen mit ihrem Eintrag im Heft
        val drop = rp.keys - head.pages.toSet(); val sizes = HashMap<String, Long>(); rp.forEach { (p, v) -> sizes[p] = (v as String).split("|").getOrNull(2)?.toLongOrNull() ?: 0 }
        if (push.isNotEmpty() || drop.isNotEmpty() || rem == null || head.ts != rem.ts) {
            if (used > BUDGET && push.isNotEmpty()) { full = true; return }
            push.forEach { (_, b) -> val p = Codec.decode(b); (p.images.map { it.file } + listOfNotNull(p.pdf?.file)).distinct().forEach { upload(it, idx) } }
            var t: String? = d?.time ?: ""; val r = rev(); val groups = ArrayList<List<Map.Entry<String, ByteArray>>>(); var cur = ArrayList<Map.Entry<String, ByteArray>>(); var n = 0
            push.entries.forEach { e -> if (n + e.value.size > BATCH && cur.isNotEmpty()) { groups += cur; cur = ArrayList(); n = 0 }; cur += e; n += e.value.size }; groups += cur
            groups.forEachIndexed { gi, g ->
                val w = ArrayList<Write>(); val f = HashMap<String, Any?>()
                g.forEach { (pid, b) -> val c = split(b); val ts = Codec.stamp(b); c.forEachIndexed { i, x -> w += Write.Put("c_notes_p_${pid}_$i", mapOf("d" to x), ts.toString()) }; (c.size until (rp[pid]?.let { parts(it) } ?: 0)).forEach { w += Write.Del("c_notes_p_${pid}_$it") }; f["p_$pid"] = "$ts|${c.size}|${b.size}"; sizes[pid] = b.size.toLong() }
                if (gi == groups.lastIndex) { drop.forEach { f["p_$it"] = null; sizes.remove(it); (0 until parts(rp[it]!!)).forEach { i -> w += Write.Del("c_notes_p_${it}_$i") } }; f["m"] = head.json().toString() }
                else if (rem == null && gi == 0) f["m"] = head.copy(pages = g.map { it.key }).json().toString()
                w += Write.Put("c_notes_b_$id", f, r, t); t = null
                if (gi == groups.lastIndex) w += Write.Put(IDX, mapOf("b_$id" to "$r|${sizes.values.sum()}"), r)
                store.commit(w)
            }
            k.rev = r
        } else k.rev = rrev
        k.ts = head.ts; k.pages.clear()
        // Nur als abgeglichen merken, was wirklich da ist. Fehlende Seiten kommen beim nächsten Mal.
        var gap = false; head.pages.forEach { p -> val s = push[p]?.let { Codec.stamp(it) } ?: time(rp[p]); val l = repo.pageTs(p); if (l == 0L) gap = true else k.pages[p] = s }
        if (gap) k.rev = ""
        known[id] = k; save()
    }
    private fun split(b: ByteArray) = (0 until maxOf(1, (b.size + PART - 1) / PART)).map { b.copyOfRange(it * PART, minOf(b.size, (it + 1) * PART)) }

    private fun fetch(pid: String, ts: Long, n: Int): ByteArray? {
        val o = java.io.ByteArrayOutputStream()
        for (i in 0 until n) { val d = store.get("c_notes_p_${pid}_$i") ?: return null; if (d.rev != ts.toString()) return null; o.write(d.r["d"] as? ByteArray ?: return null) }
        return o.toByteArray().takeIf { b -> runCatching { Codec.decode(b) }.isSuccess }
    }
    private fun pull(pid: String, ts: Long, n: Int) { fetch(pid, ts, n)?.let { need(repo.rawPage(it)); changed = true } }

    // ------------------------------------------------ Bilder und PDF
    private fun need(p: Page) { p.images.forEach { need(it.file) }; p.pdf?.let { need(it.file) } }
    private fun need(f: String) { if (f.isNotEmpty() && !repo.files.has(f)) want += f }
    private val sent = HashSet<String>()
    private fun upload(f: String, idx: Doc?) {
        if (f in sent || str(idx, "f_" + fdoc(f)) != null || !repo.files.has(f)) return
        val size = repo.files.file(f).length()
        if (size > MAX_FILE) { tooBig++; sent += f; return }
        if (used + size > BUDGET) { full = true; return }
        val c = split(repo.files.file(f).readBytes()); val r = rev()
        c.chunked(6).forEachIndexed { g, l -> store.commit(l.mapIndexed { i, x -> Write.Put("c_notes_f_${fdoc(f)}_${g * 6 + i}", mapOf("d" to x), r) }) }
        store.commit(listOf(Write.Put(IDX, mapOf("f_" + fdoc(f) to "$size|${c.size}|${System.currentTimeMillis()}"), r))); used += size; sent += f
    }
    private fun fetchFiles() {
        want.removeAll { repo.files.has(it) }; if (want.isEmpty()) return
        val idx = store.get(IDX)
        for (f in want.toList()) {
            val n = parts(str(idx, "f_" + fdoc(f)) ?: continue); val o = java.io.ByteArrayOutputStream(); var ok = true
            for (i in 0 until n) { val b = store.get("c_notes_f_${fdoc(f)}_$i")?.r?.get("d") as? ByteArray; if (b == null) { ok = false; break }; o.write(b) }
            // Der Name ist die Prüfsumme des Inhalts
            if (ok && repo.files.put(o.toByteArray(), f.substringAfterLast('.')) == f) { want -= f; changed = true }
        }
    }
    /** Entfernt Dateien aus dem Konto, die seit über 30 Tagen niemand mehr benutzt. Nur nach einem vollständigen Abgleich aufrufen. */
    fun clean(usedFiles: Set<String>) {
        if (full || want.isNotEmpty()) return
        val keep = usedFiles.map { "f_" + fdoc(it) }.toSet(); val old = System.currentTimeMillis() - 30 * 864e5
        store.get(IDX)?.r.orEmpty().filter { (k, v) -> k.startsWith("f_") && k !in keep && ((v as? String)?.split("|")?.getOrNull(2)?.toLongOrNull() ?: Long.MAX_VALUE) < old }.forEach { (k, v) ->
            store.commit(listOf(Write.Put(IDX, mapOf(k to null), rev()))); (0 until parts(v)).map { Write.Del("c_notes_f_${k.drop(2)}_$it") }.chunked(300).forEach { store.commit(it) }
        }
    }

    companion object {
        const val IDX = "c_notes_idx"
        private const val PART = 900_000
        private const val BATCH = 5_000_000
        const val MAX_FILE = 60_000_000L
        /** Das kostenlose Konto fasst 1 GB für alle Apps zusammen. Notes bleibt darunter, damit Upcurve und Planer weiterlaufen. */
        const val BUDGET = 700_000_000L

        /** [a] gilt. Was in [b] neu ist (nicht in [base]), kommt hinter seinen Vorgänger. */
        fun mergeOrder(a: List<String>, b: List<String>, base: Set<String>): List<String> {
            val o = a.toMutableList()
            b.forEachIndexed { i, id -> if (id !in o && id !in base) { val prev = b.subList(0, i).lastOrNull { it in o }; o.add(if (prev == null) 0 else o.indexOf(prev) + 1, id) } }
            return o
        }
    }
}
