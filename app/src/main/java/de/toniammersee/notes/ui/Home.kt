package de.toniammersee.notes.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.toniammersee.notes.App
import de.toniammersee.notes.core.*
import de.toniammersee.notes.data.Lesson
import de.toniammersee.notes.data.hm
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

fun newSubject(name: String = "", untis: String = "") = Subject("", name, SUBJECT_COLORS[App.it.repo.subjects.size % SUBJECT_COLORS.size], untis)

/** Heft als Karte: oben die erste Seite, darunter Titel, Fach und Datum. */
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun BookCard(b: Book, wide: Boolean, menu: () -> Unit, f: () -> Unit) {
    val repo = App.it.repo; val id = b.pages.firstOrNull(); var p by remember(id) { mutableStateOf<Page?>(null) }
    LaunchedEffect(id, b.edited) { if (id != null) p = withContext(Dispatchers.IO) { repo.page(id) } }
    Column(Modifier.clip(R16).background(C.surface).border(1.dp, C.line, R16).combinedClickable(role = Role.Button, onLongClick = menu, onClick = f).semantics { contentDescription = "Heft ${b.title}" }) {
        Box(Modifier.fillMaxWidth().height(if (wide) 132.dp else 104.dp).clipToBounds().background(if (App.it.prefs.darkPaper) Color(0xFF17151F) else Color.White)) { p?.let { Thumb(it, Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, true)) } }
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.line))
        Row(Modifier.padding(start = 14.dp, end = 2.dp, top = 6.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { Tx(b.title, T.strong, m = Modifier.weight(1f, false), lines = 1); if (b.fav) Ic(I.starOn, C.muted, 14.dp) }
                val s = repo.subject(b.subject)?.name; Tx(if (wide) listOfNotNull(s, pagesText(b.pages.size), ago(b.edited).ifEmpty { null }).joinToString(", ") else s ?: pagesText(b.pages.size), T.small, C.muted, lines = 1)
            }
            IBtn(I.more, "Mehr zu ${b.title}", color = C.muted, size = 40.dp, f = menu)
        }
    }
}

/** Kopfzeile mit den drei Bereichen, Suche und Einstellungen. Darunter der Inhalt. */
@Composable fun Shell(nav: Nav) = BoxWithConstraints(Modifier.fillMaxSize().background(C.bg)) {
    val wide = maxWidth >= 720.dp; val hub = App.it.hub; var find by remember { mutableStateOf(false) }
    // Android gibt beim Öffnen gern dem ersten Textfeld den Fokus; die Tastatur soll aber erst beim Antippen kommen
    var ready by remember { mutableStateOf(false) }; LaunchedEffect(Unit) { delay(500); ready = true }
    val search = { q: String -> nav.query = q; if (nav.tab != Tab.BOOKS) nav.tab = Tab.BOOKS }
    Column(Modifier.fillMaxSize().systemBarsPadding().displayCutoutPadding()) {
        Row(Modifier.fillMaxWidth().height(if (wide) 64.dp else 56.dp).padding(start = if (wide) 28.dp else 6.dp, end = if (wide) 32.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(Tab.BOOKS, Tab.CARDS, Tab.GRADES).forEach { t -> val on = nav.tab == t; Box(Modifier.clip(R12).clickable(role = Role.Tab) { if (t == Tab.BOOKS) nav.show("") else nav.tab = t }.semantics { selected = on }.heightIn(min = 44.dp).padding(horizontal = 12.dp), Alignment.Center) { Tx(t.label, T.strong.copy(fontSize = 16.sp), if (on) C.fg else C.muted, lines = 1) } }
            Spacer(Modifier.weight(1f))
            if (wide) Field(nav.query, "Suchen", Modifier.width(240.dp).focusProperties { canFocus = ready }, icon = I.search, low = true, f = search) else IBtn(I.search, "Suchen", find) { find = !find; if (!find) nav.query = "" else nav.tab = Tab.BOOKS }
            if (wide) Spacer(Modifier.width(8.dp))
            val warn = hub.syncError.isNotEmpty() && !hub.syncError.startsWith("Offline"); IBtn(if (warn) I.warn else I.gear, "Einstellungen", nav.tab == Tab.SETTINGS, color = if (warn) C.warn else null) { nav.tab = Tab.SETTINGS }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.line))
        if (!wide && find && nav.tab == Tab.BOOKS) Field(nav.query, "Titel, Handschrift, PDF", Modifier.padding(start = 18.dp, end = 18.dp, top = 12.dp), focus = true, icon = I.search, low = true, f = search)
        Box(Modifier.weight(1f)) { when (nav.tab) { Tab.BOOKS -> Books(nav, wide); Tab.CARDS -> Cards(nav, wide); Tab.GRADES -> GradesView(wide); Tab.SETTINGS -> Settings(nav, wide) } }
    }
}

/** Nächste Stunde als eine Zeile. Antippen öffnet das Heft dazu oder legt es an. */
@Composable private fun NextLesson(nav: Nav, m: Modifier, new: (Subject) -> Unit, subject: (Subject) -> Unit) {
    val hub = App.it.hub; val repo = App.it.repo; var now by remember { mutableStateOf(LocalDateTime.now()) }; LaunchedEffect(Unit) { while (true) { delay(20_000); now = LocalDateTime.now() } }
    val l = remember(now, hub.lessons) { hub.nextLesson(now) } ?: return
    val s = hub.subjectOf(l); val min = now.hour * 60 + now.minute; val today = l.day == now.toLocalDate(); val book = s?.let { x -> repo.books.filter { it.trash == 0L && it.subject == x.id }.maxByOrNull { it.edited } }
    val t = listOfNotNull(s?.name ?: l.title, if (today && min in l.from until l.to) "noch ${l.to - min} Minuten" else if (today) hm(l.from) else "${dayName(l.day).replace("Morgen", "morgen")} ${hm(l.from)}", l.room.ifEmpty { null }?.let { "Raum $it" }, if (l.exam) "Prüfung" else null, if (l.changed) l.note.ifEmpty { "geändert" } else null).joinToString(", ")
    Box(m.clip(R12).clickable(role = Role.Button) { when { book != null -> nav.openBook(book.id, book.pages.lastOrNull()); s != null -> new(s); else -> subject(newSubject(l.title, l.short)) } }.heightIn(min = 44.dp).padding(horizontal = 10.dp), Alignment.CenterStart) { Tx((if (today && min in l.from until l.to) "Jetzt: " else "Nächste Stunde: ") + t, T.small.copy(fontSize = 14.sp), if (l.changed) C.warn else C.muted, lines = 1) }
}

/** Hausaufgaben und Prüfungen aus dem Planer */
@Composable private fun School(nav: Nav, close: () -> Unit) {
    val l = App.it.hub.linked
    Sheet("Aufgaben", close, 480.dp) {
        if (App.it.hub.signedIn) { Tasks(l.tasks, nav, Modifier); Exams(l.exams.take(5), Modifier) }
        else { Tx("Melde dich mit deinem Upcurve-Konto an. Dann siehst du hier Hausaufgaben und Prüfungen, und deine Hefte sind auch auf dem Handy.", color = C.muted); Btn("Anmelden", true) { close(); nav.tab = Tab.SETTINGS } }
    }
}
@Composable private fun Exams(l: List<de.toniammersee.notes.data.Exam>, m: Modifier) = Column(m.fillMaxWidth()) {
    Tx("Prüfungen", T.head, m = Modifier.padding(bottom = 4.dp)); if (l.isEmpty()) Tx("Keine eingetragen. Prüfungen trägst du im Planer ein.", color = C.muted)
    l.forEach { e -> Row(Modifier.padding(vertical = 7.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Tx(e.title, T.strong, lines = 2); Tx(dayName(e.day) + if (e.due) ", Abgabe" else "", T.small, C.muted) }; Tx(inDays(e.day), T.strong, if (e.day.isBefore(LocalDate.now().plusDays(4))) C.warn else C.muted) } }
}
@Composable private fun Tasks(l: List<de.toniammersee.notes.data.Task>, nav: Nav, m: Modifier) = Column(m.fillMaxWidth()) {
    Row(verticalAlignment = Alignment.CenterVertically) { Tx("Hausaufgaben", T.head, m = Modifier.weight(1f)); IBtn(I.plus, "Hausaufgabe eintragen", color = C.fg) { nav.homework = "" } }
    if (l.isEmpty()) Tx("Nichts offen. Neue Aufgaben landen auch im Planer.", color = C.muted)
    val today = LocalDate.now()
    l.take(8).forEach { t -> Row(Modifier.fillMaxWidth().clip(R12).clickable(role = Role.Checkbox) { App.it.hub.toggleTask(t) }.padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(if (t.done) C.good else Color.Transparent).border(2.dp, if (t.done) C.good else C.muted, CircleShape), Alignment.Center) { if (t.done) Ic(I.check, C.surface, 16.dp) }
        Tx(t.title, T.strong, if (t.done) C.muted else C.fg, Modifier.weight(1f), 2); t.due?.let { Tx(dayName(it), T.small, if (!t.done && it.isBefore(today)) C.bad else C.muted) } } }
}

@Composable fun Homework(start: String, close: () -> Unit) {
    val hub = App.it.hub; val repo = App.it.repo; var s by remember { mutableStateOf("") }; var sub by remember { mutableStateOf(repo.subject(start)) }; val today = LocalDate.now(); var due by remember { mutableStateOf<LocalDate?>(today.plusDays(1)) }
    val next = remember(sub, hub.lessons) { sub?.let { x -> hub.lessons.firstOrNull { !it.off && it.day.isAfter(today) && de.toniammersee.notes.data.Hub.matches(x, it) }?.day } }
    LaunchedEffect(next) { if (next != null) due = next }
    val save = { if (s.isNotBlank()) { hub.addTask((sub?.let { it.name + ": " } ?: "") + s.trim(), due, ""); close() } }
    Sheet("Hausaufgabe", close, buttons = { Btn("Speichern", true, on = s.isNotBlank(), f = save) }) {
        if (!hub.signedIn) { Tx("Melde dich in den Einstellungen mit deinem Upcurve-Konto an. Hausaufgaben werden im Planer gespeichert.", color = C.muted); return@Sheet }
        Field(s, "Was ist zu tun?", focus = true, done = save) { s = it }
        if (repo.subjects.isNotEmpty()) { Lbl("Fach"); Pills(listOf<Subject?>(null) + repo.subjects, sub, { it?.name ?: "Keins" }) { sub = it } }
        Lbl("Bis wann"); Pills((listOfNotNull(next) + (1L..7L).map { today.plusDays(it) }).distinct() + null, due, { d -> if (d == null) "Offen" else if (d == next) "Nächste Stunde (${dayName(d)})" else dayName(d) }) { due = it }
    }
}

// ------------------------------------------------------------------------------------------ Hefte
class Hit(val book: Book, val page: Page, val n: Int, val text: String)
private fun find(q: String): List<Hit> {
    val repo = App.it.repo; val out = ArrayList<Hit>()
    for (b in repo.books.filter { it.trash == 0L }.sortedByDescending { it.edited }) b.pages.forEachIndexed { i, id ->
        if (out.size >= 60) return out; val p = repo.page(id) ?: return@forEachIndexed
        val t = (listOf(p.title) + p.texts.map { it.text } + p.ocr).filter { it.isNotBlank() }.joinToString("\n"); val k = t.indexOf(q, ignoreCase = true)
        if (k >= 0) out += Hit(b, p, i + 1, t.substring(maxOf(0, k - 30), minOf(t.length, k + q.length + 60)).replace('\n', ' '))
    }
    return out
}

@Composable private fun Books(nav: Nav, wide: Boolean) {
    val repo = App.it.repo; val f = nav.filter; val q = nav.query.trim(); var hits by remember { mutableStateOf<List<Hit>>(emptyList()) }; var byName by remember { mutableStateOf(false) }; var menu by remember { mutableStateOf(false) }; var school by remember { mutableStateOf(false) }
    var new by remember { mutableStateOf<String?>(null) }; var more by remember { mutableStateOf<Book?>(null) }; var edit by remember { mutableStateOf<Subject?>(null) }; var wipe by remember { mutableStateOf(false) }
    val s = repo.subject(f); val bin = f == "-"; val empty = repo.books.none { it.trash == 0L }
    val books = repo.books.filter { (it.trash != 0L) == bin && (f in listOf("", "-") || f == "*" && it.fav || it.subject == f) && (it.title.contains(q, true) || repo.subject(it.subject)?.name?.contains(q, true) == true) }.let { l -> if (byName) l.sortedBy { it.title.lowercase() } else l.sortedByDescending { it.edited } }
    LaunchedEffect(q) { if (q.length < 2) hits = emptyList() else { delay(250); hits = withContext(Dispatchers.Default) { find(q) } } }
    val side = if (wide) 40.dp else 18.dp
    LazyVerticalGrid(GridCells.Adaptive(if (wide) 240.dp else 150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(side, if (wide) 20.dp else 12.dp), horizontalArrangement = Arrangement.spacedBy(if (wide) 16.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(if (wide) 16.dp else 12.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) { Column {
            Row(Modifier.padding(bottom = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Box { Row(Modifier.clip(R12).clickable(role = Role.Button) { menu = true }.heightIn(min = 44.dp).padding(end = 8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Tx(when { bin -> "Papierkorb"; f == "*" -> "Favoriten"; s != null -> s.name; else -> "Alle Fächer" }, T.title, lines = 1); Ic(I.down, C.muted, 20.dp) }
                    Drop(menu, { menu = false }) {
                        val go = { x: String -> menu = false; nav.show(x) }
                        Pick("Alle Fächer", f == "") { go("") }; repo.subjects.forEach { x -> Pick(x.name, f == x.id, { menu = false; edit = x }) { go(x.id) } }; Item(I.plus, "Neues Fach") { menu = false; edit = newSubject() }
                        Line(); Pick("Favoriten", f == "*") { go("*") }; Pick("Papierkorb", bin) { go("-") }
                        Line(); Item(I.list, if (byName) "Nach Datum sortieren" else "Nach Name sortieren") { menu = false; byName = !byName }
                    } }
                if (wide) NextLesson(nav, Modifier.weight(1f).wrapContentWidth(Alignment.End), { new = it.id }, { edit = it }); if (!wide || App.it.hub.nextLesson(LocalDateTime.now()) == null) Spacer(Modifier.weight(1f))
                if (bin) { if (books.isNotEmpty()) Btn("Leeren", bad = true) { wipe = true } }
                else { val n = App.it.hub.linked.tasks.count { !it.done }; if (wide) Btn(if (n > 0) "Aufgaben ($n)" else "Aufgaben") { school = true } else IBtn(I.check, "Aufgaben") { school = true }; if (wide) Btn("Neues Heft", icon = I.plus) { new = s?.id ?: "" } else IBtn(I.plus, "Neues Heft") { new = s?.id ?: "" } }
            }
            if (!wide) NextLesson(nav, Modifier.offset(x = (-10).dp), { new = it.id }, { edit = it })
        } }
        items(books, key = { it.id }) { b -> BookCard(b, wide, { more = b }) { if (bin) more = b else nav.openBook(b.id) } }
        if (books.isEmpty() && hits.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { when {
            q.isNotEmpty() -> Empty("Nichts gefunden", if (App.it.prefs.ocr) "Neue Seiten sind erst nach ein paar Sekunden durchsuchbar." else "Um auch Handschrift zu finden, schalte in den Einstellungen die Texterkennung ein.")
            bin -> Empty("Der Papierkorb ist leer", "Gelöschte Hefte liegen hier, bis du ihn leerst."); f == "*" -> Empty("Noch keine Favoriten", "Tippe bei einem Heft auf die drei Punkte und wähle „Favorit“.")
            empty -> Empty("Dein erstes Heft", "Leg eins an oder hol deine alten Notizen in den Einstellungen dazu.") { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Btn("Heft anlegen", true) { new = "" }; Btn("Übernehmen") { nav.tab = Tab.SETTINGS } } }
            else -> Empty("Noch keine Hefte", "Leg ein neues an oder öffne eine PDF.") } }
        if (hits.isNotEmpty()) { item(span = { GridItemSpan(maxLineSpan) }) { Tx("Auf Seiten gefunden", T.head) }
            items(hits, key = { "h" + it.page.id }, span = { GridItemSpan(maxLineSpan) }) { h -> Row(Modifier.fillMaxWidth().clip(R16).background(C.surface).border(1.dp, C.line, R16).clickable { nav.openBook(h.book.id, h.page.id) }.padding(12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Thumb(h.page, Modifier.width(52.dp)); Column { Tx(h.book.title + ", Seite " + h.n, T.strong, lines = 1); Tx(h.text, T.small, C.muted, lines = 2) } } } }
    }
    new?.let { NewBook(nav, it) { new = null } }; more?.let { BookMenu(it, nav) { more = null } }; edit?.let { SubjectSheet(it, nav) { edit = null } }; if (school) School(nav) { school = false }
    if (wipe) Ask("Papierkorb leeren?", "${books.size} Hefte werden endgültig gelöscht, auch auf deinen anderen Geräten.", "Endgültig löschen", true, { wipe = false }) { books.forEach { repo.deleteBook(it.id) } }
}
@Composable fun Line() = Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(C.line))
@Composable fun Pick(s: String, on: Boolean, edit: (() -> Unit)? = null, f: () -> Unit) = Row(Modifier.fillMaxWidth().clip(R12).background(if (on) C.surface2 else Color.Transparent).clickable(role = Role.Button, onClick = f).heightIn(min = 44.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) { Tx(s, T.strong, m = Modifier.weight(1f), lines = 1); if (edit != null) IBtn(I.pen, "$s bearbeiten", color = C.muted, f = edit) }

@Composable fun Thumb(p: Page, m: Modifier = Modifier) {
    val d = App.it.prefs.darkPaper; val repo = App.it.repo; val v = maxOf(p.ts, repo.pageTs(p.id)); var b by remember(p.id, v, d) { mutableStateOf(repo.thumbNow(p.id, v, d)) }
    LaunchedEffect(p.id, v, p.strokes.size, d) { if (b == null) b = withContext(Dispatchers.Default) { runCatching { repo.thumb(p.copy(ts = v), d) }.getOrNull() } }
    Box(m.aspectRatio(PAGE_W / p.h).clip(RoundedCornerShape(5.dp)).background(if (d) Color(0xFF17151F) else Color.White)) { b?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun PaperPick(sel: Paper, f: (Paper) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Paper.entries.forEach { p -> Column(Modifier.width(76.dp).clip(R12).clickable(role = Role.RadioButton) { f(p) }.padding(3.dp), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio(.8f).clip(RoundedCornerShape(6.dp)).background(Color.White).border(if (p == sel) 2.5.dp else 1.dp, if (p == sel) C.accent else C.line, RoundedCornerShape(6.dp)).drawBehind { val k = size.width / 560f
            Templates.layers(p, 800f).forEach { l -> val c = Color(l.color); for (i in 0 until l.lines.size / 4) drawLine(c, Offset(l.lines[4 * i] * k, l.lines[4 * i + 1] * k), Offset(l.lines[4 * i + 2] * k, l.lines[4 * i + 3] * k), 1f); for (i in 0 until l.dots.size / 2) drawCircle(c, 1.1f * density, Offset(l.dots[2 * i] * k, l.dots[2 * i + 1] * k)) } })
        Tx(p.label, T.small.copy(fontSize = 12.sp, lineHeight = 14.sp), if (p == sel) C.fg else C.muted) } }
}

@Composable private fun NewBook(nav: Nav, subject: String, close: () -> Unit) {
    val repo = App.it.repo; var t by remember { mutableStateOf("") }; var s by remember { mutableStateOf(subject) }; var p by remember { mutableStateOf(enumOr(App.it.prefs.paper, Paper.GRID)) }
    val go = { App.it.prefs.paper = p.name; val b = repo.newBook(t.trim().ifEmpty { repo.subject(s)?.name ?: "Neues Heft" }, s, p); close(); nav.openBook(b.id) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> close(); if (u != null) nav.incoming = listOf(u) }
    Sheet("Neues Heft", close, 560.dp, { Btn("PDF öffnen", icon = I.pdf) { pick.launch(arrayOf("application/pdf")) }; Btn("Heft anlegen", true, f = go) }) {
        Field(t, "Titel, zum Beispiel " + (repo.subject(s)?.name ?: "Analysis"), done = go) { t = it }
        if (repo.subjects.isNotEmpty()) { Lbl("Fach"); Pills(listOf<Subject?>(null) + repo.subjects, repo.subject(s), { it?.name ?: "Keins" }) { s = it?.id ?: "" } }
        Lbl("Papier"); PaperPick(p) { p = it }
    }
}

@Composable fun BookMenu(b: Book, nav: Nav, close: () -> Unit) {
    val repo = App.it.repo; var ed by remember { mutableStateOf(false) }; var t by remember { mutableStateOf(b.title) }; var s by remember { mutableStateOf(b.subject) }; var del by remember { mutableStateOf(false) }
    if (del) return Ask("Endgültig löschen?", "„${b.title}“ wird auf allen Geräten gelöscht. Das lässt sich nicht rückgängig machen.", "Endgültig löschen", true, close) { repo.deleteBook(b.id) }
    if (ed) return Sheet("Heft bearbeiten", close, buttons = { Btn("Speichern", true) { repo.book(b.id)?.let { repo.putBook(it.copy(title = t.trim().ifEmpty { b.title }, subject = s)) }; close() } }) { Field(t, "Titel") { t = it }; if (repo.subjects.isNotEmpty()) { Lbl("Fach"); Pills(listOf<Subject?>(null) + repo.subjects, repo.subject(s), { it?.name ?: "Keins" }) { s = it?.id ?: "" } } }
    Sheet(b.title, close, 400.dp) { Column {
        if (b.trash != 0L) { Item(I.undo, "Wiederherstellen") { repo.putBook(b.copy(trash = 0)); close() }; Item(I.trash, "Endgültig löschen", bad = true) { del = true } }
        else {
            Item(I.pen, "Titel und Fach ändern") { ed = true }
            Item(if (b.fav) I.starOn else I.star, if (b.fav) "Kein Favorit mehr" else "Favorit") { repo.putBook(b.copy(fav = !b.fav)); close() }
            Item(I.share, "Als PDF teilen") { close(); nav.work("Heft wird geladen", { b.pages.mapNotNull { repo.page(it) } }) { nav.sharePdf(b.title, it) } }
            Item(I.copy, "Duplizieren") { close(); nav.work("Heft wird kopiert", { val pg = b.pages.mapNotNull { repo.page(it) }.map { it.copy(id = newId(), ts = 0) }; pg }) { repo.newBook(b.title + " (Kopie)", b.subject, b.paper, it) } }
            Item(I.trash, "In den Papierkorb", bad = true) { repo.putBook(b.copy(trash = System.currentTimeMillis())); close(); App.it.hub.toast = "Im Papierkorb" }
        }
    } }
}

@Composable fun SubjectSheet(s: Subject, nav: Nav, close: () -> Unit) {
    val repo = App.it.repo; var n by remember { mutableStateOf(s.name) }; var u by remember { mutableStateOf(s.untis) }; var del by remember { mutableStateOf(false) }; val new = s.id.isEmpty()
    if (del) return Ask("${s.name} löschen?", "Die Hefte bleiben erhalten und stehen dann ohne Fach unter „Alle Fächer“.", "Fach löschen", true, close) { repo.putSubject(s.copy(del = true)); repo.books.filter { it.subject == s.id }.forEach { repo.putBook(it.copy(subject = "")) }; if (nav.filter == s.id) nav.filter = "" }
    val save = { if (n.isNotBlank()) { repo.putSubject(s.copy(id = s.id.ifEmpty { newId() }, name = n.trim(), untis = u.trim(), order = if (new) repo.subjects.size else s.order)); close() } }
    Sheet(if (new) "Neues Fach" else "Fach bearbeiten", close, buttons = { if (!new) Btn("Löschen", bad = true) { del = true }; Btn("Speichern", true, on = n.isNotBlank(), f = save) }) {
        Field(n, "Name", focus = new, done = save) { n = it }
        if (App.it.hub.untisOn) { Lbl("Kürzel in Untis, falls es anders heißt"); Field(u, "zum Beispiel M") { u = it } }
    }
}

/** Geteilte oder ausgewählte Dateien: neues Heft oder an ein vorhandenes anhängen */
@Composable fun Incoming(nav: Nav) {
    val l = nav.incoming; if (l.isEmpty()) return; val repo = App.it.repo; val first = remember(l) { repo.nameOf(l[0]) }; var t by remember(l) { mutableStateOf(first.substringBeforeLast('.')) }; var s by remember(l) { mutableStateOf(repo.subject(nav.filter)?.id ?: "") }; var to by remember(l) { mutableStateOf<Book?>(null) }; val close = { nav.incoming = emptyList() }
    fun pages(u: List<Uri>): List<Page> = u.flatMap { x -> if (App.it.contentResolver.getType(x) == "application/pdf" || repo.nameOf(x).endsWith(".pdf", true)) repo.pdfPages(x) else listOf(repo.bitmapOf(x)?.let { b -> Page(paper = Paper.BLANK, images = listOf(repo.place(b, PAGE_H, .94f))) } ?: throw Exception("Das Bild lässt sich nicht lesen.")) }
    Sheet("Importieren", close, 520.dp, { Btn(if (to == null) "Als neues Heft" else "Anhängen", true) { val b = to; val title = t.trim().ifEmpty { "Import" }; close()
        nav.work("Wird importiert", { pages(l) }) { pg -> if (b == null) nav.openBook(repo.newBook(title, s, Paper.BLANK, pg).id) else { val sv = pg.map { repo.savePage(it) }; repo.book(b.id)?.let { repo.putBook(it.copy(pages = it.pages + sv.map { x -> x.id }), true) }; nav.openBook(b.id, sv.first().id) } } } }) {
        Tx(if (l.size == 1) first else "${l.size} Dateien", color = C.muted); Lbl("Wohin"); Pills(listOf<Book?>(null) + repo.books.filter { it.trash == 0L }.sortedByDescending { it.edited }.take(10), to, { it?.title ?: "Neues Heft" }) { to = it }
        if (to == null) { Field(t, "Titel") { t = it }; if (repo.subjects.isNotEmpty()) { Lbl("Fach"); Pills(listOf<Subject?>(null) + repo.subjects, repo.subject(s), { it?.name ?: "Keins" }) { s = it?.id ?: "" } } }
    }
}
