package de.toniammersee.notes.ui

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import de.toniammersee.notes.App
import de.toniammersee.notes.core.*
import de.toniammersee.notes.data.PdfExport
import java.io.File
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab(val label: String) { BOOKS("Hefte"), CARDS("Karten"), GRADES("Noten"), SETTINGS("Einstellungen") }

/** Wo man gerade ist, und Dinge, die jede Ansicht braucht. */
class Nav {
    var tab by mutableStateOf(Tab.BOOKS)
    /** Filter in „Hefte“: Fach-Kennung, "" = alle, "*" = Favoriten, "-" = Papierkorb */
    var filter by mutableStateOf("")
    /** Suchtext aus der Kopfzeile */
    var query by mutableStateOf("")
    /** Offene Hefte: eins oder zwei nebeneinander */
    val open = mutableStateListOf<String>()
    var startPage = HashMap<String, String>()
    var incoming by mutableStateOf<List<Uri>>(emptyList())
    var busy by mutableStateOf("")
    var homework by mutableStateOf<String?>(null)

    fun openBook(id: String, page: String? = null) { if (page != null) startPage[id] = page; open.clear(); open += id }
    fun show(f: String) { filter = f; query = ""; tab = Tab.BOOKS }

    /** Längere Arbeit im Hintergrund; Fehler erscheinen als Meldung. */
    fun <X> work(label: String, f: suspend () -> X, done: (X) -> Unit = {}) {
        App.it.hub.scope.launch {
            busy = label
            try { val r = withContext(Dispatchers.IO) { f() }; busy = ""; done(r) } catch (e: Throwable) { busy = ""; App.it.hub.toast = if (e is OutOfMemoryError) "Dafür reicht der Speicher nicht. Teile die Datei auf." else e.message ?: "Das hat nicht geklappt." }
        }
    }
}

fun shareFile(f: File, mime: String) {
    val u = FileProvider.getUriForFile(App.it, App.it.packageName + ".files", f)
    val i = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri("", u) }
    App.it.startActivity(Intent.createChooser(i, "Teilen").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
fun shareDir() = File(App.it.cacheDir, "share").apply { deleteRecursively(); mkdirs() }
fun fileName(s: String) = s.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().take(60).ifEmpty { "Notes" }
fun Nav.sharePdf(title: String, pages: List<Page>) = work("PDF wird erstellt", { File(shareDir(), fileName(title) + ".pdf").also { f -> f.outputStream().use { PdfExport.write(App.it.repo, pages, it) } } }) { shareFile(it, "application/pdf") }

private val DAYS = listOf("Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag", "Sonntag")
fun dayName(d: LocalDate, now: LocalDate = LocalDate.now()): String = when (val n = ChronoUnit.DAYS.between(now, d)) { 0L -> "Heute"; 1L -> "Morgen"; -1L -> "Gestern"; in 2..6 -> DAYS[d.dayOfWeek.value - 1]; else -> "${DAYS[d.dayOfWeek.value - 1].take(2)}, ${d.dayOfMonth}.${d.monthValue}." + if (n > 300 || n < -300) d.year.toString() else "" }
fun inDays(d: LocalDate): String = when (val n = ChronoUnit.DAYS.between(LocalDate.now(), d)) { 0L -> "heute"; 1L -> "morgen"; else -> "in $n Tagen" }
fun ago(t: Long): String = if (t == 0L) "" else dayName(java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()).toLocalDate())
fun pagesText(n: Int) = if (n == 1) "1 Seite" else "$n Seiten"
