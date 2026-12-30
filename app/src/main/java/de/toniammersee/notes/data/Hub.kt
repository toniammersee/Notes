package de.toniammersee.notes.data

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.toniammersee.notes.core.*
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** Hält alles zusammen, was im Hintergrund läuft: Abgleich mit dem Konto, Planer, Untis, Texterkennung. */
class Hub(private val app: Application, private val repo: Repo, private val prefs: Prefs) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val cloud = Cloud(prefs)
    var signedIn by mutableStateOf(cloud.uid != null); private set
    var linked by mutableStateOf(Linked.parse(prefs.planer)); private set
    var lessons by mutableStateOf(runCatching { Untis.from(JSONArray(prefs.untis)) }.getOrDefault(emptyList())); private set
    var untisOn by mutableStateOf(prefs.untisLogin.isNotEmpty()); private set
    var untisError by mutableStateOf(""); private set
    var syncing by mutableStateOf(""); private set
    var syncError by mutableStateOf(""); private set
    var syncNote by mutableStateOf(""); private set
    var lastSync by mutableStateOf(prefs.sp.getLong("lastSync", 0)); private set
    /** Kurze Meldung am unteren Rand; die Oberfläche zeigt sie und leert sie wieder. */
    var toast by mutableStateOf("")
    /** Steigt, wenn der Abgleich Seiten geändert hat: offene Hefte laden dann nach. */
    var pulled by mutableStateOf(0); private set
    /** Offene Hefte sichern hier vor dem Abgleich ihren Stand. */
    val flush = LinkedHashSet<() -> Unit>()
    var started = false; private set

    private val lock = Mutex()
    private var later: Job? = null
    private var ocrJob: Job? = null

    init { repo.onChange = { scope.launch { soon() } } }

    fun start() {
        started = true; refresh()
        scope.launch { delay(4000); index() }
    }
    fun refresh() { sync(); loadUntis() }
    private fun soon() { later?.cancel(); later = scope.launch { delay(6000); sync(); index() } }

    // ---------------------------------------------------------------- Konto
    suspend fun signIn(email: String, pw: String) { withContext(Dispatchers.IO) { cloud.signIn(email.trim(), pw) }; signedIn = true; sync() }
    suspend fun signInGoogle(token: String) { withContext(Dispatchers.IO) { cloud.signInGoogle(token) }; signedIn = true; sync() }
    fun signOut() { cloud.signOut(); signedIn = false; linked = Linked(); prefs.planer = ""; syncError = "" }

    fun sync() {
        if (!signedIn || !started) return
        scope.launch {
            if (!lock.tryLock()) return@launch
            try {
                flush.toList().forEach { it() }
                syncing = "Abgleich läuft"
                withContext(Dispatchers.IO) {
                    val s = Sync(repo, cloud, cloud.uid!!, { prefs.sp.getLong("gradesTs", 0) }, { prefs.sp.edit().putLong("gradesTs", it).apply() })
                    s.progress = { n -> scope.launch { if (syncing.isNotEmpty()) syncing = "Gleicht „$n“ ab" } }
                    runCatching { loadPlaner() }.onFailure { if (it is CloudError && (it.offline || it.auth)) throw it }
                    s.run()
                    if (System.currentTimeMillis() - prefs.sp.getLong("cleaned", 0) > 7 * 864e5) { repo.cleanFiles()?.let { s.clean(it) }; prefs.sp.edit().putLong("cleaned", System.currentTimeMillis()).apply() }
                    withContext(Dispatchers.Main) {
                        syncError = ""; if (s.changed) pulled++
                        syncNote = when { s.full -> "Der Speicher im Konto ist voll. Neue Seiten bleiben auf diesem Gerät, bis du Hefte löschst."; s.tooBig > 0 -> "${s.tooBig} Dateien sind größer als 60 MB und bleiben auf diesem Gerät."; else -> "" }
                    }
                }
                lastSync = System.currentTimeMillis(); prefs.sp.edit().putLong("lastSync", lastSync).apply()
            } catch (e: Exception) {
                val c = e as? CloudError
                // Offline ist kein Fehler, den man sehen muss. Ein Konflikt löst sich beim nächsten Mal.
                if (c?.conflict == true) soon() else syncError = when { c?.offline == true -> "Offline. Der Abgleich läuft weiter, sobald du Internet hast."; c != null -> c.message!!; else -> "Der Abgleich ist fehlgeschlagen: ${e.message ?: e.javaClass.simpleName}" }
            } finally { syncing = ""; lock.unlock() }
        }
    }

    private suspend fun loadPlaner() {
        val ev = cloud.get("c_planer_events"); val ta = cloud.get("c_planer_tasks")
        val ham = if (System.currentTimeMillis() - prefs.sp.getLong("hamAt", 0) > 36e5 || linked.hamster == null) runCatching { Planer.hamster(cloud.get("c_core"), cloud.pub()) }.getOrNull().also { prefs.sp.edit().putLong("hamAt", System.currentTimeMillis()).apply() } else null
        withContext(Dispatchers.Main) { keep(Linked(Planer.exams(ev?.r.orEmpty(), LocalDate.now()), Planer.tasks(ta?.r.orEmpty()), ham ?: linked.hamster)) }
    }
    private fun keep(l: Linked) { linked = l; prefs.planer = l.json() }

    fun addTask(title: String, due: LocalDate?, note: String) = put(Planer.newTask(title, due, note), "Im Planer gespeichert")
    fun toggleTask(t: Task) = put(Planer.toggled(t), null)
    private fun put(t: Task, ok: String?) {
        val before = linked
        keep(before.copy(tasks = (before.tasks.filter { it.id != t.id } + t).sortedWith(compareBy({ it.done }, { it.due ?: LocalDate.MAX }))))
        scope.launch {
            try { withContext(Dispatchers.IO) { cloud.commit(listOf(Planer.write(t))) }; if (ok != null) toast = ok }
            catch (e: Exception) { keep(before); toast = "Nicht im Planer gespeichert: ${e.message}" }
        }
    }

    // ---------------------------------------------------------------- Untis
    suspend fun connectUntis(l: Untis.Login) {
        val r = withContext(Dispatchers.IO) { Untis.load(l) }
        prefs.untisLogin = withContext(Dispatchers.IO) { Vault.seal(l.json()) }; untisOn = true; keep(r)
    }
    fun disconnectUntis() { prefs.untisLogin = ""; prefs.untis = ""; untisOn = false; untisError = ""; lessons = emptyList() }
    private fun keep(l: List<Lesson>) { lessons = l; prefs.untis = Untis.json(l).toString(); untisError = "" }
    private fun loadUntis() {
        if (!untisOn) return
        scope.launch {
            try { keep(withContext(Dispatchers.IO) { Untis.load(Vault.open(prefs.untisLogin)?.let { Untis.parse(it) } ?: throw CloudError("Der Zugang lässt sich nicht mehr öffnen. Verbinde Untis neu.")) }) }
            catch (e: Exception) { if ((e as? CloudError)?.offline != true) untisError = e.message ?: "Untis konnte nicht geladen werden." }
        }
    }
    /** Laufende oder nächste Stunde; ab 10 Minuten vor Beginn zählt die nächste. */
    fun nextLesson(now: LocalDateTime = LocalDateTime.now()): Lesson? {
        val m = now.hour * 60 + now.minute; val l = lessons.filter { !it.off }
        val soon = l.firstOrNull { it.day == now.toLocalDate() && it.from - m in 0..10 }
        return soon ?: l.firstOrNull { it.day == now.toLocalDate() && m in it.from until it.to } ?: l.filter { it.day > now.toLocalDate() || it.day == now.toLocalDate() && it.from > m }.minWithOrNull(compareBy({ it.day }, { it.from }))
    }
    fun subjectOf(l: Lesson): Subject? = repo.subjects.firstOrNull { matches(it, l) }

    // ---------------------------------------------------------------- Texterkennung für die Suche
    fun index() {
        if (!prefs.ocr || ocrJob?.isActive == true || !started) return
        ocrJob = scope.launch(Dispatchers.Default) {
            if (!Ocr.prepare()) return@launch
            for (b in repo.books.filter { it.trash == 0L }.sortedByDescending { it.edited }) for (id in b.pages) {
                val p = repo.page(id) ?: continue; if (p.ocrFor == p.ts || p.empty) continue
                val t = runCatching { Ocr.page(p, repo.files) }.getOrNull() ?: continue
                // Nur eintragen, wenn die Seite inzwischen nicht verändert wurde. Der Zeitstempel bleibt: Suchtext ist keine Bearbeitung.
                if (repo.page(id)?.ts == p.ts) repo.rawPage(Codec.encode(p.copy(ocr = t, ocrFor = p.ts)))
                delay(30)
            }
        }
    }

    companion object {
        fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
        /** Fach zur Stunde: gemerktes Untis-Kürzel, gleicher Name, sonst Wortanfang („Mathe“ passt zu „Mathematik“). */
        fun matches(s: Subject, l: Lesson): Boolean {
            val t = norm(l.title); val k = norm(l.short); val n = norm(s.name); val u = s.untis.split(",").map { norm(it) }.filter { it.isNotEmpty() }
            return u.any { it == k || it == t } || n.isNotEmpty() && (n == t || n == k || n.length >= 3 && t.startsWith(n) || t.length >= 3 && n.startsWith(t))
        }
    }
}
