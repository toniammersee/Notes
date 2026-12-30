package de.toniammersee.notes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import de.toniammersee.notes.App
import de.toniammersee.notes.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Leitner-System: gewusst = ein Fach weiter, nicht gewusst = zurück auf Anfang. Abstände in Tagen. */
val LEITNER = listOf(0, 1, 3, 7, 14, 30)
fun answered(c: Card, ok: Boolean, now: Long = System.currentTimeMillis()): Card {
    if (ok && c.due > now) return c // freiwillig geübt: Abstand bleibt
    val b = if (ok) minOf(c.box + 1, 5) else 0; return c.copy(box = b, due = if (ok) now + LEITNER[b] * 86_400_000L else now) }

@Composable private fun Side(img: String, text: String, m: Modifier = Modifier) = Column(m, Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    var b by remember(img) { mutableStateOf<android.graphics.Bitmap?>(null) }; LaunchedEffect(img, App.it.hub.pulled) { if (img.isNotEmpty()) b = withContext(Dispatchers.IO) { App.it.repo.files.image(img) } }
    b?.let { Image(it.asImageBitmap(), null, Modifier.weight(1f, false).clip(R12).background(Color.White), contentScale = ContentScale.Fit) }; if (text.isNotEmpty()) Tx(text, T.head)
}

@Composable fun Cards(nav: Nav, wide: Boolean) {
    val repo = App.it.repo; val now = System.currentTimeMillis(); var learn by remember { mutableStateOf<List<Card>?>(null) }; var f by remember { mutableStateOf<String?>(null) }; var edit by remember { mutableStateOf<Card?>(null) }
    learn?.let { l -> return Learn(l) { learn = null } }
    val all = repo.cards.filter { f == null || it.subject == f }; val due = all.filter { it.due <= now }
    LazyVerticalGrid(GridCells.Adaptive(if (wide) 220.dp else 150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(if (wide) 32.dp else 18.dp, if (wide) 26.dp else 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Tx("Karteikarten", T.title)
            val sub = repo.subjects.filter { s -> repo.cards.any { it.subject == s.id } }; if (sub.isNotEmpty()) Pills(listOf<Subject?>(null) + sub, repo.subject(f ?: ""), { it?.name ?: "Alle" }, { it?.let { x -> Color(x.color) } }) { f = it?.id }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { if (all.isNotEmpty()) Btn(if (due.isEmpty()) "Trotzdem üben" else if (due.size == 1) "1 Karte lernen" else "${due.size} Karten lernen", due.isNotEmpty(), I.cards) { learn = due.ifEmpty { all }.shuffled() }; Btn("Neue Karte", icon = I.plus) { edit = Card(id = "", subject = f ?: "") } }
        } }
        if (all.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Empty("Noch keine Karten", "Umkreise im Heft etwas mit dem Lasso und wähle „Karteikarte“. Oder schreib eine Karte von Hand.") }
        items(all.sortedBy { it.due }, key = { it.id }) { c -> Column(Modifier.clip(R16).background(C.surface).clickable { edit = c }.padding(12.dp), Arrangement.spacedBy(8.dp)) { Side(c.front, c.frontText, Modifier.fillMaxWidth().height(120.dp)); Tx(if (c.due <= now) "Jetzt fällig" else "Wieder " + ago(c.due), T.small, if (c.due <= now) C.accentInk else C.muted) } }
    }
    edit?.let { CardSheet(it) { edit = null } }
}

@Composable fun CardSheet(c: Card, close: () -> Unit) {
    val repo = App.it.repo; val new = c.id.isEmpty(); var a by remember { mutableStateOf(c.frontText) }; var b by remember { mutableStateOf(c.backText) }; var s by remember { mutableStateOf(c.subject) }
    Sheet(if (new) "Neue Karte" else "Karte", close, 520.dp, { if (!new) Btn("Löschen", bad = true) { repo.putCard(c.copy(del = true)); close() }; Btn("Speichern", true, on = (c.front + a).isNotBlank() && (c.back + b).isNotBlank()) { repo.putCard(c.copy(id = c.id.ifEmpty { newId() }, frontText = a.trim(), backText = b.trim(), subject = s)); close() } }) {
        Lbl("Vorderseite"); if (c.front.isNotEmpty()) Side(c.front, "", Modifier.fillMaxWidth().heightIn(max = 180.dp)); Field(a, if (c.front.isEmpty()) "Frage" else "Text dazu, wenn du magst", lines = 2) { a = it }
        Lbl("Rückseite"); if (c.back.isNotEmpty()) Side(c.back, "", Modifier.fillMaxWidth().heightIn(max = 180.dp)); Field(b, "Antwort", lines = 2) { b = it }
        if (repo.subjects.isNotEmpty()) { Lbl("Fach"); Pills(listOf<Subject?>(null) + repo.subjects, repo.subject(s), { it?.name ?: "Keins" }, { it?.let { x -> Color(x.color) } }) { s = it?.id ?: "" } }
    }
}

@Composable private fun Learn(start: List<Card>, close: () -> Unit) {
    var l by remember { mutableStateOf(start) }; var open by remember { mutableStateOf(false) }; var ok by remember { mutableIntStateOf(0) }; val c = l.firstOrNull(); BackHandler(onBack = close)
    Column(Modifier.fillMaxSize().padding(20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { IBtn(I.close, "Beenden", f = close); Tx(if (c == null) "" else if (l.size == 1) "Letzte Karte" else "Noch ${l.size} Karten", T.strong, C.muted) }
        if (c == null) { Spacer(Modifier.weight(1f)); App.it.hub.linked.hamster?.takeIf { App.it.prefs.hamster }?.let { Ham(it, Mood.CHEER, Modifier.size(150.dp)) }; Tx("Geschafft", T.title); Tx(if (start.size == 1) "Eine Karte gelernt." else "${start.size} Karten gelernt, $ok davon auf Anhieb gewusst.", color = C.muted); Btn("Fertig", true, f = close); Spacer(Modifier.weight(1f)); return@Column }
        Column(Modifier.weight(1f).widthIn(max = 760.dp).fillMaxWidth().clip(R16).background(C.surface).clickable(!open) { open = true }.verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Side(c.front, c.frontText, Modifier.heightIn(max = 420.dp)); if (open) { Box(Modifier.fillMaxWidth().height(1.dp).background(C.line)); Side(c.back, c.backText, Modifier.heightIn(max = 420.dp)) }
        }
        fun next(k: Boolean) { App.it.repo.putCard(answered(c, k)); if (k && l.size > 0 && start.contains(c)) ok++; open = false; l = if (k) l.drop(1) else l.drop(1) + c.copy(box = 0, ts = c.ts + 1) }
        if (open) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Btn("Nochmal", icon = I.undo) { next(false) }; Btn("Gewusst", true, I.check) { next(true) } } else Btn("Umdrehen", true) { open = true }
    }
}
