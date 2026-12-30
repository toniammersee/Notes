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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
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

fun colorOf(s: Subject?) = if (s == null) Color(0xFF9C99B3) else Color(s.color)
private val Ink = Color(0xFF1B1233)

/** Heft im Regal: Deckel in der Farbe des Fachs, dunkler Rücken links. Das eine Element, das auffallen darf. */
@OptIn(ExperimentalFoundationApi::class)
@Composable fun Cover(b: Book, m: Modifier = Modifier, long: (() -> Unit)? = null, f: () -> Unit) {
    val c = colorOf(App.it.repo.subject(b.subject)); val spine = lerp(c, Ink, .38f)
    Box(m.aspectRatio(.74f).clip(RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 12.dp, bottomEnd = 12.dp)).drawBehind { drawRect(c); drawRect(spine, size = Size(size.width * .085f, size.height)); drawRect(Color.White.copy(alpha = .22f), Offset(size.width * .085f, 0f), Size(1.dp.toPx(), size.height)) }
        .combinedClickable(role = Role.Button, onLongClick = long, onClick = f).semantics { contentDescription = "Heft ${b.title}" }) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(start = 20.dp, end = 10.dp, top = 12.dp, bottom = 10.dp)) { val room = maxWidth.value; Column(Modifier.fillMaxSize()) {
            // Lange Wörter werden kleiner gesetzt statt mitten im Wort umgebrochen
            val word = b.title.split(' ', '-').maxOf { it.length }; val fs = (room / LocalDensity.current.fontScale / (word * .5f)).coerceIn(14f, 21f)
            Tx(b.title, T.head.copy(fontSize = fs.sp, lineHeight = (fs + 2).sp), Ink, lines = 4); Spacer(Modifier.weight(1f))
            Tx(pagesText(b.pages.size), T.small, Ink.copy(alpha = .78f), lines = 1)
        } }
        if (b.fav) Ic(I.starOn, Ink.copy(alpha = .8f), 17.dp, Modifier.align(Alignment.BottomEnd).padding(9.dp))
    }
}

@Composable fun Shell(nav: Nav) = BoxWithConstraints(Modifier.fillMaxSize().background(C.bg)) {
    val wide = maxWidth >= 720.dp
    if (wide) Row(Modifier.fillMaxSize()) { Rail(nav); Box(Modifier.weight(1f).fillMaxHeight().systemBarsPadding().displayCutoutPadding()) { Content(nav, true) } }
    else Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).statusBarsPadding()) { Content(nav, false) }
        Row(Modifier.fillMaxWidth().background(C.surface).navigationBarsPadding().padding(4.dp)) {
            listOf(Triple(Tab.START, I.home, "Start"), Triple(Tab.BOOKS, I.books, "Hefte"), Triple(Tab.CARDS, I.cards, "Karten"), Triple(Tab.GRADES, I.grade, "Noten"), Triple(Tab.SETTINGS, I.gear, "Mehr")).forEach { (t, i, n) ->
                val on = nav.tab == t; Column(Modifier.weight(1f).clip(R12).clickable(role = Role.Tab) { nav.tab = t }.padding(vertical = 7.dp), Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) { Ic(i, if (on) C.accentInk else C.muted); Tx(n, T.small.copy(fontSize = 12.sp), if (on) C.accentInk else C.muted, lines = 1) }
            }
        }
    }
}
@Composable private fun Content(nav: Nav, wide: Boolean) = when (nav.tab) { Tab.START -> Start(nav, wide); Tab.BOOKS -> Books(nav, wide); Tab.CARDS -> Cards(nav, wide); Tab.GRADES -> GradesView(wide); Tab.SETTINGS -> Settings(nav, wide) }

@Composable private fun Rail(nav: Nav) {
    val repo = App.it.repo; var edit by remember { mutableStateOf<Subject?>(null) }
    Column(Modifier.width(236.dp).fillMaxHeight().background(C.surface).systemBarsPadding().padding(horizontal = 12.dp, vertical = 14.dp)) {
        Tx("Notes", T.title, C.accentInk, Modifier.padding(start = 12.dp, bottom = 12.dp))
        RailRow(I.home, "Start", nav.tab == Tab.START) { nav.tab = Tab.START }
        RailRow(I.books, "Alle Hefte", nav.tab == Tab.BOOKS && nav.filter == "") { nav.show("") }
        RailRow(I.star, "Favoriten", nav.tab == Tab.BOOKS && nav.filter == "*") { nav.show("*") }
        Row(Modifier.padding(start = 12.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) { Tx("Fächer", T.small, C.muted, Modifier.weight(1f)); IBtn(I.plus, "Neues Fach", color = C.muted, size = 38.dp) { edit = Subject(id = "", name = "", color = SUBJECT_COLORS[repo.subjects.size % SUBJECT_COLORS.size]) } }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            repo.subjects.forEach { s -> RailRow(null, s.name, nav.tab == Tab.BOOKS && nav.filter == s.id, Color(s.color), long = { edit = s }) { nav.show(s.id) } }
            if (repo.subjects.isEmpty()) Tx("Lege deine Fächer an, dann sortieren sich die Hefte von selbst.", T.small, C.muted, Modifier.padding(12.dp, 4.dp))
        }
        RailRow(I.cards, "Karteikarten", nav.tab == Tab.CARDS, n = repo.cards.count { it.due <= System.currentTimeMillis() }) { nav.tab = Tab.CARDS }
        RailRow(I.grade, "Noten", nav.tab == Tab.GRADES) { nav.tab = Tab.GRADES }
        RailRow(I.trash, "Papierkorb", nav.tab == Tab.BOOKS && nav.filter == "-") { nav.show("-") }
        RailRow(I.gear, "Einstellungen", nav.tab == Tab.SETTINGS, warn = App.it.hub.syncError.isNotEmpty() && !App.it.hub.syncError.startsWith("Offline")) { nav.tab = Tab.SETTINGS }
    }
    edit?.let { SubjectSheet(it, nav) { edit = null } }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun RailRow(i: ImageVector?, s: String, on: Boolean, dot: Color? = null, n: Int = 0, warn: Boolean = false, long: (() -> Unit)? = null, f: () -> Unit) =
    Row(Modifier.fillMaxWidth().clip(R12).background(if (on) C.surface2 else Color.Transparent).combinedClickable(role = Role.Tab, onLongClick = long, onClick = f).heightIn(min = 44.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (i != null) Ic(i, if (on) C.accentInk else C.muted, 21.dp) else Box(Modifier.width(21.dp), Alignment.Center) { Box(Modifier.size(9.dp, 16.dp).clip(RoundedCornerShape(2.dp)).background(dot ?: C.muted)) }
        Tx(s, T.strong, if (on) C.fg else C.fg.copy(alpha = .86f), Modifier.weight(1f), 1); if (n > 0) Tx("$n", T.small, C.accentInk); if (warn) Ic(I.warn, C.warn, 18.dp)
    }

// ------------------------------------------------------------------------------------------ Start
@Composable private fun Start(nav: Nav, wide: Boolean) {
    val repo = App.it.repo; val hub = App.it.hub; var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { delay(20_000); now = LocalDateTime.now() } }
    val books = repo.books.filter { it.trash == 0L }.sortedByDescending { it.edited }; val lesson = remember(now, hub.lessons) { hub.nextLesson(now) }
    var new by remember { mutableStateOf<Subject?>(null) }; var plain by remember { mutableStateOf(false) }; var menu by remember { mutableStateOf<Book?>(null) }; var subj by remember { mutableStateOf<Subject?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (wide) 32.dp else 18.dp, vertical = if (wide) 26.dp else 14.dp), Arrangement.spacedBy(if (wide) 30.dp else 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                if (lesson != null) Now(lesson, now, nav, wide, { new = it }, { subj = it })
                else if (books.isNotEmpty()) { val b = books.first(); Tx("Zuletzt offen", T.body, C.muted); Tx(b.title, if (wide) T.hero else T.title, lines = 2); Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(10.dp)) { Btn("Weiterschreiben", true, I.pen) { nav.openBook(b.id, b.pages.lastOrNull()) } } }
                else { Tx("Dein erstes Heft", if (wide) T.hero else T.title); Tx("Leg eins an oder hol deine alten Notizen und PDFs in den Einstellungen dazu.", color = C.muted); Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(10.dp)) { Btn("Neues Heft", true, I.plus) { plain = true }; Btn("Übernehmen") { nav.tab = Tab.SETTINGS } } }
            }
            if (App.it.prefs.hamster && hub.linked.hamster != null && wide) HamBubble(now)
        }
        if (books.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Tx("Zuletzt", T.head, m = Modifier.weight(1f)); Btn("Neues Heft", icon = I.plus) { plain = true } }
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp)) { books.take(12).forEach { b -> Column(Modifier.width(if (wide) 142.dp else 118.dp), Arrangement.spacedBy(7.dp)) { Cover(b, long = { menu = b }) { nav.openBook(b.id) }; Tx(ago(b.edited), T.small, C.muted, lines = 1) } } }
        }
        val ex = hub.linked.exams.take(5); val ta = hub.linked.tasks
        if (hub.signedIn) { val a: @Composable (Modifier) -> Unit = { m -> Exams(ex, m) }; val b: @Composable (Modifier) -> Unit = { m -> Tasks(ta, nav, m) }
            if (wide) Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) { b(Modifier.weight(1f)); a(Modifier.weight(1f)) } else { b(Modifier); a(Modifier) } }
        else CardBox(Modifier.fillMaxWidth()) { Tx("Mit Upcurve und Planer verbinden", T.head); Tx("Melde dich mit deinem Upcurve-Konto an. Dann siehst du hier Prüfungen und Hausaufgaben, und deine Hefte sind auch auf dem Handy.", color = C.muted, m = Modifier.padding(top = 4.dp, bottom = 12.dp)); Btn("Anmelden") { nav.tab = Tab.SETTINGS } }
        if (!hub.untisOn) Row(Modifier.fillMaxWidth().clip(R16).clickable { nav.tab = Tab.SETTINGS }.background(C.surface).padding(18.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Ic(I.qr, C.accentInk); Column(Modifier.weight(1f)) { Tx("Stundenplan verbinden", T.strong); Tx("Dann liegt hier immer das Heft der nächsten Stunde.", T.small, C.muted) }; Ic(I.next, C.muted) }
    }
    new?.let { NewBook(nav, it.id) { new = null } }; if (plain) NewBook(nav, "") { plain = false }; menu?.let { BookMenu(it, nav) { menu = null } }; subj?.let { SubjectSheet(it, nav) { subj = null } }
}

@Composable private fun Now(l: Lesson, now: LocalDateTime, nav: Nav, wide: Boolean, new: (Subject) -> Unit, addSubject: (Subject) -> Unit) {
    val repo = App.it.repo; val s = App.it.hub.subjectOf(l); val m = now.hour * 60 + now.minute; val today = l.day == now.toLocalDate()
    val books = if (s == null) emptyList() else repo.books.filter { it.trash == 0L && it.subject == s.id }.sortedByDescending { it.edited }
    Row(horizontalArrangement = Arrangement.spacedBy(if (wide) 26.dp else 16.dp), verticalAlignment = Alignment.CenterVertically) {
        books.firstOrNull()?.let { b -> Cover(b, Modifier.width(if (wide) 150.dp else 96.dp)) { nav.openBook(b.id, b.pages.lastOrNull()) } }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Tx(when { today && m in l.from until l.to -> "Jetzt, noch ${l.to - m} Minuten"; today && l.from - m <= 90 -> "In ${l.from - m} Minuten"; else -> "${dayName(l.day)} um ${hm(l.from)}" }, T.body, C.muted)
            Tx(s?.name ?: l.title, if (wide) T.hero else T.title, lines = 2)
            val info = listOfNotNull(l.room.ifEmpty { null }?.let { "Raum $it" }, if (l.exam) "Prüfung" else null, if (l.changed) l.note.ifEmpty { "Geändert" } else null).joinToString(", "); if (info.isNotEmpty()) Tx(info, color = if (l.changed) C.warn else C.fg)
            Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(10.dp)) { when { books.isNotEmpty() -> Btn("Weiterschreiben", true, I.pen) { nav.openBook(books[0].id, books[0].pages.lastOrNull()) }; s != null -> Btn("Heft anlegen", true, I.plus) { new(s) }; else -> Btn("Fach anlegen", true, I.plus) { addSubject(Subject("", l.title, SUBJECT_COLORS[repo.subjects.size % SUBJECT_COLORS.size], l.short)) } } }
        }
    }
}
@Composable private fun HamBubble(now: LocalDateTime) {
    val l = App.it.hub.linked; val h = l.hamster!!; val today = now.toLocalDate(); val over = l.tasks.count { !it.done && it.due != null && it.due.isBefore(today) }; val ex = l.exams.firstOrNull(); val due = l.tasks.count { !it.done && it.due == today.plusDays(1) }
    val s = when { over > 0 -> if (over == 1) "Eine Hausaufgabe ist überfällig." else "$over Hausaufgaben sind überfällig."; ex != null && !ex.day.isAfter(today.plusDays(7)) -> "${ex.title} ist ${inDays(ex.day)}."; due > 0 -> if (due == 1) "Für morgen ist noch eine Aufgabe offen." else "Für morgen sind noch $due Aufgaben offen."; h.streak >= 2 -> "Deine Gym-Streak: ${h.streak} Tage."; else -> "Alles erledigt. Stark!" }
    Column(Modifier.width(190.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) { Ham(h, when { over > 0 -> Mood.SAD; now.hour >= 22 || now.hour < 6 -> Mood.SLEEPY; else -> Mood.HAPPY }, Modifier.size(118.dp)); Tx(s, T.small, C.muted) }
}
@Composable private fun Exams(l: List<de.toniammersee.notes.data.Exam>, m: Modifier) = CardBox(m.fillMaxWidth()) {
    Tx("Prüfungen", T.head, m = Modifier.padding(bottom = 8.dp)); if (l.isEmpty()) Tx("Keine eingetragen. Prüfungen trägst du im Planer ein.", color = C.muted)
    l.forEach { e -> Row(Modifier.padding(vertical = 7.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Tx(e.title, T.strong, lines = 2); Tx(dayName(e.day) + if (e.due) ", Abgabe" else "", T.small, C.muted) }; Tx(inDays(e.day), T.strong, if (e.day.isBefore(LocalDate.now().plusDays(4))) C.warn else C.muted) } }
}
@Composable private fun Tasks(l: List<de.toniammersee.notes.data.Task>, nav: Nav, m: Modifier) = CardBox(m.fillMaxWidth()) {
    Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { Tx("Hausaufgaben", T.head, m = Modifier.weight(1f)); IBtn(I.plus, "Hausaufgabe eintragen", color = C.accentInk) { nav.homework = "" } }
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
        if (repo.subjects.isNotEmpty()) { Lbl("Fach"); Pills(listOf<Subject?>(null) + repo.subjects, sub, { it?.name ?: "Keins" }, { it?.let { x -> Color(x.color) } }) { sub = it } }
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
    val repo = App.it.repo; val f = nav.filter; var q by remember { mutableStateOf("") }; var hits by remember { mutableStateOf<List<Hit>>(emptyList()) }; var byName by remember { mutableStateOf(false) }
    var new by remember { mutableStateOf(false) }; var menu by remember { mutableStateOf<Book?>(null) }; var edit by remember { mutableStateOf<Subject?>(null) }; var wipe by remember { mutableStateOf(false) }
    val s = repo.subject(f); val bin = f == "-"
    val books = repo.books.filter { (it.trash != 0L) == bin && (f in listOf("", "-") || f == "*" && it.fav || it.subject == f) && it.title.contains(q.trim(), true) }.let { l -> if (byName) l.sortedBy { it.title.lowercase() } else l.sortedByDescending { it.edited } }
    LaunchedEffect(q) { if (q.trim().length < 2) hits = emptyList() else { delay(250); hits = withContext(Dispatchers.Default) { find(q.trim()) } } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) nav.incoming = listOf(u) }
    LazyVerticalGrid(GridCells.Adaptive(if (wide) 142.dp else 104.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(if (wide) 32.dp else 18.dp, if (wide) 26.dp else 14.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tx(when { bin -> "Papierkorb"; f == "*" -> "Favoriten"; s != null -> s.name; else -> "Alle Hefte" }, T.title, m = Modifier.weight(1f), lines = 1)
                if (s != null) IBtn(I.gear, "Fach bearbeiten", color = C.muted) { edit = s }
                if (!bin) IBtn(if (byName) I.list else I.clock, if (byName) "Nach Name sortiert" else "Nach Datum sortiert", color = C.muted) { byName = !byName }
                if (bin && books.isNotEmpty()) Btn("Leeren", bad = true) { wipe = true }
            }
            if (!wide) Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { Pill("Alle", f == "") { nav.filter = "" }; repo.subjects.forEach { x -> Pill(x.name, f == x.id, Color(x.color)) { nav.filter = x.id } }; Pill("Favoriten", f == "*") { nav.filter = "*" }; Pill("Papierkorb", bin) { nav.filter = "-" }; Pill("Fach", false, icon = I.plus) { edit = Subject("", "", SUBJECT_COLORS[repo.subjects.size % SUBJECT_COLORS.size]) } }
            if (!bin) { Field(q, "Titel, Handschrift und PDF durchsuchen", icon = I.search) { q = it }; Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Btn("Neues Heft", true, I.plus) { new = true }; Btn("PDF", icon = I.pdf) { pick.launch(arrayOf("application/pdf")) } } }
        } }
        items(books, key = { it.id }) { b -> Column(verticalArrangement = Arrangement.spacedBy(7.dp)) { Cover(b, long = { menu = b }) { if (bin) menu = b else nav.openBook(b.id) }; Row(verticalAlignment = Alignment.CenterVertically) { Tx(ago(b.edited), T.small, C.muted, Modifier.weight(1f), 1); IBtn(I.more, "Mehr zu ${b.title}", color = C.muted, size = 34.dp) { menu = b } } } }
        if (books.isEmpty() && hits.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { when { q.isNotEmpty() -> Empty("Nichts gefunden", if (App.it.prefs.ocr) "Neue Seiten sind erst nach ein paar Sekunden durchsuchbar." else "Um auch Handschrift zu finden, schalte in den Einstellungen die Texterkennung ein."); bin -> Empty("Der Papierkorb ist leer", "Gelöschte Hefte liegen hier, bis du ihn leerst."); f == "*" -> Empty("Noch keine Favoriten", "Tippe bei einem Heft auf die drei Punkte und wähle „Favorit“."); else -> Empty("Noch keine Hefte", "Leg ein neues an oder importiere eine PDF.") } }
        if (hits.isNotEmpty()) { item(span = { GridItemSpan(maxLineSpan) }) { Tx("Auf Seiten gefunden", T.head) }
            items(hits, key = { "h" + it.page.id }, span = { GridItemSpan(maxLineSpan) }) { h -> Row(Modifier.fillMaxWidth().clip(R16).background(C.surface).clickable { nav.openBook(h.book.id, h.page.id) }.padding(12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Thumb(h.page, Modifier.width(52.dp)); Column { Tx(h.book.title + ", Seite " + h.n, T.strong, lines = 1); Tx(h.text, T.small, C.muted, lines = 2) } } } }
    }
    if (new) NewBook(nav, s?.id ?: "") { new = false }; menu?.let { BookMenu(it, nav) { menu = null } }; edit?.let { SubjectSheet(it, nav) { edit = null } }
    if (wipe) Ask("Papierkorb leeren?", "${books.size} Hefte werden endgültig gelöscht, auch auf deinen anderen Geräten.", "Endgültig löschen", true, { wipe = false }) { books.forEach { repo.deleteBook(it.id) } }
}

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
    Sheet("Neues Heft", close, 560.dp, { Btn("Heft anlegen", true, f = go) }) {
        Field(t, "Titel, zum Beispiel " + (repo.subject(s)?.name ?: "Analysis"), done = go) { t = it }
        if (repo.subjects.isNotEmpty()) { Lbl("Fach"); Pills(listOf<Subject?>(null) + repo.subjects, repo.subject(s), { it?.name ?: "Keins" }, { it?.let { x -> Color(x.color) } }) { s = it?.id ?: "" } }
        Lbl("Papier"); PaperPick(p) { p = it }
    }
}

@Composable fun BookMenu(b: Book, nav: Nav, close: () -> Unit) {
    val repo = App.it.repo; var ed by remember { mutableStateOf(false) }; var t by remember { mutableStateOf(b.title) }; var s by remember { mutableStateOf(b.subject) }; var del by remember { mutableStateOf(false) }
    if (del) return Ask("Endgültig löschen?", "„${b.title}“ wird auf allen Geräten gelöscht. Das lässt sich nicht rückgängig machen.", "Endgültig löschen", true, close) { repo.deleteBook(b.id) }
    if (ed) return Sheet("Heft bearbeiten", close, buttons = { Btn("Speichern", true) { repo.book(b.id)?.let { repo.putBook(it.copy(title = t.trim().ifEmpty { b.title }, subject = s)) }; close() } }) { Field(t, "Titel") { t = it }; if (repo.subjects.isNotEmpty()) { Lbl("Fach"); Pills(listOf<Subject?>(null) + repo.subjects, repo.subject(s), { it?.name ?: "Keins" }, { it?.let { x -> Color(x.color) } }) { s = it?.id ?: "" } } }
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
    val repo = App.it.repo; var n by remember { mutableStateOf(s.name) }; var c by remember { mutableStateOf(s.color) }; var u by remember { mutableStateOf(s.untis) }; var del by remember { mutableStateOf(false) }; val new = s.id.isEmpty()
    if (del) return Ask("${s.name} löschen?", "Die Hefte bleiben erhalten und stehen dann ohne Fach unter „Alle Hefte“.", "Fach löschen", true, close) { repo.putSubject(s.copy(del = true)); repo.books.filter { it.subject == s.id }.forEach { repo.putBook(it.copy(subject = "")) }; if (nav.filter == s.id) nav.filter = "" }
    val save = { if (n.isNotBlank()) { repo.putSubject(s.copy(id = s.id.ifEmpty { newId() }, name = n.trim(), color = c, untis = u.trim(), order = if (new) repo.subjects.size else s.order)); close() } }
    Sheet(if (new) "Neues Fach" else "Fach bearbeiten", close, buttons = { if (!new) Btn("Löschen", bad = true) { del = true }; Btn("Speichern", true, on = n.isNotBlank(), f = save) }) {
        Field(n, "Name", focus = new, done = save) { n = it }
        Row(Modifier.horizontalScroll(rememberScrollState())) { SUBJECT_COLORS.forEach { x -> Dot(Color(x), x == c, 32.dp) { c = x } } }
        if (App.it.hub.untisOn) { Lbl("Kürzel in Untis, falls es anders heißt"); Field(u, "zum Beispiel M") { u = it } }
    }
}

/** Geteilte oder ausgewählte Dateien: neues Heft oder an ein vorhandenes anhängen */
@Composable fun Incoming(nav: Nav) {
    val l = nav.incoming; if (l.isEmpty()) return; val repo = App.it.repo; val first = remember(l) { repo.nameOf(l[0]) }; var t by remember(l) { mutableStateOf(first.substringBeforeLast('.')) }; var s by remember(l) { mutableStateOf(repo.subject(nav.filter)?.id ?: "") }; var to by remember(l) { mutableStateOf<Book?>(null) }; val close = { nav.incoming = emptyList() }
    fun pages(u: List<Uri>): List<Page> = u.flatMap { x -> if (App.it.contentResolver.getType(x) == "application/pdf" || repo.nameOf(x).endsWith(".pdf", true)) repo.pdfPages(x) else listOf(repo.bitmapOf(x)?.let { b -> Page(paper = Paper.BLANK, images = listOf(repo.place(b, PAGE_H, .94f))) } ?: throw Exception("Das Bild lässt sich nicht lesen.")) }
    Sheet("Importieren", close, 520.dp, { Btn(if (to == null) "Als neues Heft" else "Anhängen", true) { val b = to; val title = t.trim().ifEmpty { "Import" }; close()
        nav.work("Wird importiert", { pages(l) }) { pg -> if (b == null) nav.openBook(repo.newBook(title, s, Paper.BLANK, pg).id) else { val sv = pg.map { repo.savePage(it) }; repo.book(b.id)?.let { repo.putBook(it.copy(pages = it.pages + sv.map { x -> x.id }), true) }; nav.openBook(b.id, sv.first().id) } } } }) {
        Tx(if (l.size == 1) first else "${l.size} Dateien", color = C.muted); Lbl("Wohin"); Pills(listOf<Book?>(null) + repo.books.filter { it.trash == 0L }.sortedByDescending { it.edited }.take(10), to, { it?.title ?: "Neues Heft" }, { it?.let { b -> colorOf(repo.subject(b.subject)) } }) { to = it }
        if (to == null) { Field(t, "Titel") { t = it }; if (repo.subjects.isNotEmpty()) { Lbl("Fach"); Pills(listOf<Subject?>(null) + repo.subjects, repo.subject(s), { it?.name ?: "Keins" }, { it?.let { x -> Color(x.color) } }) { s = it?.id ?: "" } } }
    }
}
