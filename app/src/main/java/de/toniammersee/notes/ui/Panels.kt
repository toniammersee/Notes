package de.toniammersee.notes.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.toniammersee.notes.App
import de.toniammersee.notes.core.*
import de.toniammersee.notes.data.*
import de.toniammersee.notes.ink.*
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable private fun Slide(v: Float, r: ClosedFloatingPointRange<Float>, m: Modifier = Modifier, f: (Float) -> Unit) = Slider(v, f, m, valueRange = r, colors = SliderDefaults.colors(thumbColor = C.accent, activeTrackColor = C.accent, inactiveTrackColor = C.surface2))
@Composable private fun Pic(b: Bitmap?, m: Modifier = Modifier) = Box(m.fillMaxWidth().clip(R12).background(Color.White), Alignment.Center) { b?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize().padding(6.dp), contentScale = ContentScale.Fit) } }

fun mm(w: Float) = "%.1f mm".format(java.util.Locale.GERMANY, w * 210 / PAGE_W)

/** Stift oder Marker einstellen; steht im Fenster unter der Strichbreite. */
@Composable fun PenPanel(p: Prefs, custom: () -> Unit) = Column(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(14.dp)) {
    val mark = p.tool == Tool.MARKER.name; val w = if (mark) p.markWidth else p.penWidth; val kind = enumOr(p.penKind, PenKind.FOUNTAIN); val color = if (mark) p.markColor else p.penColor
    val set = { x: Float -> val v = Math.round(x).toFloat().coerceIn(1f, 100f); if (mark) p.markWidth = v else p.penWidth = v }
    if (!mark) { Pills(listOf(PenKind.FOUNTAIN, PenKind.FINELINER), kind, { it.label }) { p.penKind = it.name }; Pills(listOf(0, 1, 2), p.penDash, { listOf("Linie", "Striche", "Punkte")[it] }) { p.penDash = it } }
    Column { Row { Lbl("Breite"); Spacer(Modifier.weight(1f)); Tx(mm(if (mark) w * Prefs.MARK_FACTOR else w), T.small) }
        Row(verticalAlignment = Alignment.CenterVertically) { IBtn(I.minus, "Dünner", color = C.muted, size = 40.dp) { set(w - 1) }; Slide(w, 1f..(if (mark) 60f else 24f), Modifier.weight(1f), set); IBtn(I.plus, "Dicker", color = C.muted, size = 40.dp) { set(w + 1) } } }
    Column { Lbl("Farbe"); @OptIn(ExperimentalLayoutApi::class) FlowRow(Modifier.offset(x = (-6).dp)) { ((if (mark) Prefs.MARK_COLORS else Prefs.PEN_COLORS) + p.colors.takeLast(5)).distinct().forEach { x -> Dot(Color(x), color == x, label = if (mark) "Markerfarbe" else "Stiftfarbe") { p.color(x) } }; IBtn(I.plus, "Eigene Farbe", color = C.muted, size = 38.dp, f = custom) } }
    val cur = if (mark) Pen(PenKind.HIGHLIGHTER, p.markColor, w) else Pen(kind, p.penColor, w, p.penDash); val has = cur in p.pens
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Lbl("Gemerkte Stifte"); @OptIn(ExperimentalLayoutApi::class) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        p.pens.forEach { x -> FavPen(x, x == cur) { p.use(x) } }
        if (has || p.pens.size < 8) Pill(if (has) "Vergessen" else "Merken", false) { p.pens = if (has) p.pens - cur else p.pens + cur } } }
}
@Composable private fun FavPen(p: Pen, on: Boolean, f: () -> Unit) = Row(Modifier.clip(R12).background(if (on) C.surface2 else Color.Transparent).border(1.dp, if (on) C.edge else C.line, R12).clickable(role = Role.Button, onClick = f).semantics { contentDescription = "Gemerkter Stift ${p.kind.label}" }.heightIn(min = 40.dp).padding(horizontal = 10.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
    Box(Modifier.size(12.dp).clip(CircleShape).background(Color(p.color)).border(1.dp, C.fg.copy(alpha = .38f), CircleShape)); Tx(mm(if (p.kind == PenKind.HIGHLIGHTER) p.width * Prefs.MARK_FACTOR else p.width), T.small, lines = 1) }

@Composable fun ColorSheet(start: Int, close: () -> Unit, f: (Int) -> Unit) {
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(start, it) } }; var h by remember { mutableFloatStateOf(hsv[0]) }; var s by remember { mutableFloatStateOf(hsv[1]) }; var v by remember { mutableFloatStateOf(hsv[2]) }; val c = Color.hsv(h.coerceIn(0f, 360f), s, v)
    @Composable fun Bar(l: List<Color>) = Box(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(Brush.horizontalGradient(l)))
    Sheet("Farbe", close, 420.dp, { Btn("Übernehmen", true) { f(c.toArgb()); close() } }) {
        Row(Modifier.horizontalScroll(rememberScrollState())) { (Prefs.PEN_COLORS + App.it.prefs.colors.reversed()).forEach { x -> Dot(Color(x), c.toArgb() == x, 30.dp) { FloatArray(3).also { a -> android.graphics.Color.colorToHSV(x, a); h = a[0]; s = a[1]; v = a[2] } } } }
        Box(Modifier.fillMaxWidth().height(52.dp).clip(R12).background(c).border(1.dp, C.line, R12))
        Column { Lbl("Farbton"); Bar((0..6).map { Color.hsv(it * 60f % 360, 1f, 1f) }); Slide(h, 0f..359f) { h = it } }; Column { Lbl("Kräftigkeit"); Bar(listOf(Color.hsv(h, 0f, v), Color.hsv(h, 1f, v))); Slide(s, 0f..1f) { s = it } }; Column { Lbl("Helligkeit"); Bar(listOf(Color.Black, Color.hsv(h, s, 1f))); Slide(v, 0f..1f) { v = it } }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable fun PagesSheet(st: EditorState, cur: Int, nav: Nav, book: Book, close: () -> Unit, go: (Int) -> Unit) {
    var title by remember { mutableStateOf("") }; var pick by remember { mutableStateOf<Set<String>>(emptySet()) }; var move by remember { mutableStateOf(false) }; var marks by remember { mutableStateOf(false) }; val gs = rememberLazyGridState(maxOf(0, cur - 2))
    val l = st.pages.withIndex().filter { !marks || it.value.mark }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) { Column(Modifier.fillMaxSize().background(C.bg).systemBarsPadding()) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            IBtn(I.close, "Schließen", f = close); Tx(when { move -> "Tippe die Seite an, vor die sie sollen"; pick.isNotEmpty() -> if (pick.size == 1) "1 Seite ausgewählt" else "${pick.size} Seiten ausgewählt"; else -> "Seiten" }, T.head, m = Modifier.weight(1f), lines = 1)
            if (pick.isEmpty()) IBtn(if (marks) I.markOn else I.mark, "Nur Lesezeichen", marks) { marks = !marks }
        }
        LazyVerticalGrid(GridCells.Adaptive(128.dp), Modifier.weight(1f), gs, PaddingValues(18.dp, 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            itemsIndexed(l, key = { _, x -> x.value.id }) { _, x -> val p = x.value; val on = p.id in pick
                Column(Modifier.clip(R12).background(if (on) C.surface2 else Color.Transparent).combinedClickable(onLongClick = { pick = pick + p.id }) {
                    if (move) { val s = st.pages.filter { it.id in pick }; if (p.id !in pick) { val rest = st.pages.filter { it.id !in pick }.toMutableList(); rest.addAll(rest.indexOfFirst { it.id == p.id }, s); st.commit(rest) }; move = false; pick = emptySet() } else if (pick.isNotEmpty()) pick = if (on) pick - p.id else pick + p.id else go(x.index)
                }.padding(6.dp), Arrangement.spacedBy(6.dp)) {
                    Box { Thumb(p, Modifier.fillMaxWidth().border(if (on || x.index == cur) 2.5.dp else 0.dp, if (on || x.index == cur) C.accent else Color.Transparent, RoundedCornerShape(5.dp))); if (p.mark) Ic(I.markOn, Color(0xFFC2332F), 22.dp, Modifier.align(Alignment.TopEnd).padding(end = 4.dp)) }
                    Tx("${x.index + 1}" + if (p.title.isEmpty()) "" else "  ${p.title}", T.small, if (x.index == cur) C.accentInk else C.muted, lines = 1) } }
        }
        if (marks && l.isEmpty()) Empty("Keine Lesezeichen", "Setze eins über die drei Punkte im Heft.")
        Row(Modifier.fillMaxWidth().background(C.surface).horizontalScroll(rememberScrollState()).padding(12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (pick.isEmpty()) Tx("Halte eine Seite gedrückt, um sie zu verschieben, zu teilen oder zu löschen.", T.small, C.muted)
            else { Btn("Verschieben", main = move) { move = !move }; Btn("Doppeln", icon = I.copy) { val s = st.pages.filter { it.id in pick }; st.addPages(st.pages.indexOfLast { it.id in pick } + 1, s.map { it.copy(id = newId(), ts = 0, ocrFor = 0) }); pick = emptySet() }
                Btn("Als PDF teilen", icon = I.share) { nav.sharePdf(book.title, st.pages.filter { it.id in pick }) }; if (pick.size == 1) Btn("Titel", icon = I.text) { title = pick.first() }; Btn("Löschen", icon = I.trash, bad = true) { st.removePages(pick); pick = emptySet() }; Btn("Fertig") { pick = emptySet(); move = false } }
        }
    } }
    if (title.isNotEmpty()) { var t by remember { mutableStateOf(st.page(title)?.title ?: "") }; val ok = { st.edit(title) { it.copy(title = t.trim()) }; title = ""; pick = emptySet() }; Sheet("Titel der Seite", { title = "" }, 420.dp, { Btn("Speichern", true, f = ok) }) { Field(t, "Titel", focus = true, done = ok) { t = it } } }
}

@Composable fun AudioSheet(dir: File, close: () -> Unit, record: () -> Unit) {
    val p = App.it.prefs; var n by remember { mutableIntStateOf(0) }; val l = remember(n) { Audio.takes(dir).reversed() }; val fmt = remember { DateTimeFormatter.ofPattern("d.M.yyyy, HH:mm") }; var ask by remember { mutableStateOf(false) }
    if (ask) return Ask("Vor der Aufnahme", "Unterricht darfst du nur aufnehmen, wenn alle, die zu hören sind, einverstanden sind. Frag vorher nach.", "Verstanden, aufnehmen", close = close) { p.recordHint = true; record() }
    Sheet("Aufnahmen", close, 460.dp, { Btn("Aufnahme starten", true, I.mic) { if (p.recordHint) record() else ask = true } }) {
        if (l.isEmpty()) Tx("Beim Abspielen leuchtet auf, was du gerade geschrieben hast. Tippst du dann auf eine Stelle im Heft, springt der Ton dorthin.", color = C.muted)
        l.forEach { t -> Row(Modifier.fillMaxWidth().clip(R12).clickable { Audio.play(t); close() }.padding(start = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Ic(I.play, C.accentInk); Tx(Instant.ofEpochMilli(t.start).atZone(ZoneId.systemDefault()).format(fmt), T.strong, m = Modifier.weight(1f)); IBtn(I.share, "Teilen", color = C.muted) { shareFile(t.file.copyTo(File(shareDir(), "Aufnahme.m4a"), true), "audio/mp4") }; IBtn(I.trash, "Aufnahme löschen", color = C.muted) { t.file.delete(); n++ } } }
    }
}

@Composable private fun Count(s: String, v: Int, max: Int, set: (Int) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) { Tx(s, T.strong, m = Modifier.weight(1f)); IBtn(I.minus, "Weniger $s") { set(maxOf(1, v - 1)) }; Tx("$v", T.head, m = Modifier.width(40.dp).wrapContentWidth()); IBtn(I.plus, "Mehr $s") { set(minOf(max, v + 1)) } }
@Composable fun TableSheet(close: () -> Unit, f: (Int, Int) -> Unit) {
    var r by remember { mutableIntStateOf(4) }; var k by remember { mutableIntStateOf(3) }
    Sheet("Tabelle", close, 400.dp, { Btn("Einfügen", true) { close(); f(r, k) } }) { Count("Zeilen", r, 20) { r = it }; Count("Spalten", k, 12) { k = it } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun FormulaSheet(close: () -> Unit, f: (Bitmap) -> Unit) { var s by remember { mutableStateOf("") }; val b = remember(s) { if (s.isBlank()) null else runCatching { Formula.render(s, 0xFF111111.toInt()) }.getOrNull() }
    Sheet("Formel", close, 500.dp, { Btn("Einfügen", true, on = b != null) { close(); f(b!!) } }) { Pic(b, Modifier.height(110.dp)); Field(s, "zum Beispiel x = (-b + sqrt(b^2-4ac))/(2a)", focus = true) { s = it }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { listOf("^2", "_1", "/", "sqrt(", "pi", "alpha", "beta", "delta", "lambda", "<=", ">=", "!=", "->", "sum", "int").forEach { x -> Pill(x, false) { s += x } } } } }

@Composable fun GraphSheet(close: () -> Unit, f: (Insert) -> Unit) {
    var e by remember { mutableStateOf("x^2-4") }; var a by remember { mutableStateOf("-5") }; var b by remember { mutableStateOf("5") }; var pts by remember { mutableStateOf("") }; var an by remember { mutableStateOf(true) }
    val x0 = a.replace(',', '.').toDoubleOrNull(); val x1 = b.replace(',', '.').toDoubleOrNull(); val ok = x0 != null && x1 != null && x1 > x0 && (e.isBlank() || (0..20).any { Calc.eval(e, false, x0 + (x1 - x0) * it / 20) != null }) && (e.isNotBlank() || pts.isNotBlank()); var ins by remember { mutableStateOf<Insert?>(null) }; var pic by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(e, a, b, pts, an) {
        if (!ok) { ins = null; return@LaunchedEffect }
        delay(200); withContext(Dispatchers.Default) { val i = runCatching { functionGraph(e, x0!!, x1!!, FunctionGraph.parsePoints(pts), an, 0xFF1565C0.toInt()) }.getOrNull(); val p = i?.let { PageRenderer(App.it.repo.files).bitmap(Page(h = 1000f, paper = Paper.BLANK, strokes = it.strokes, texts = it.texts), false, 700) }; withContext(Dispatchers.Main) { ins = i; if (p != null) pic = p } } }
    Sheet("Funktionsgraph", close, 540.dp, { Btn("Einfügen", true, on = ok && ins != null) { close(); f(ins!!) } }) { Pic(pic, Modifier.height(230.dp)); Field(e, "f(x), zum Beispiel sin(x)") { e = it }; if (!ok) Tx("Prüfe Funktion und Bereich. Erlaubt sind + - * / ^, sin, cos, tan, ln, log, exp, sqrt, pi, e und x.", T.small, C.warn)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Column(Modifier.weight(1f)) { Lbl("x von"); Field(a, "-5", type = KeyboardType.Text) { a = it } }; Column(Modifier.weight(1f)) { Lbl("bis"); Field(b, "5") { b = it } } }; Field(pts, "Punkte, zum Beispiel (1|2) (3|4)") { pts = it }; Toggle("Kurvendiskussion dazuschreiben", v = an) { an = it } }
}

@Composable fun CalcSheet(close: () -> Unit, f: (String) -> Unit) {
    var s by remember { mutableStateOf("") }; var deg by remember { mutableStateOf(true) }; val r = remember(s, deg) { if (s.isBlank()) null else Calc.eval(s.replace('×', '*').replace('÷', '/').replace('−', '-'), deg) }
    Sheet("Taschenrechner", close, 420.dp, { Btn("Ins Heft schreiben", on = r != null) { close(); f("$s = ${Calc.fmt(r!!)}") } }) {
        Field(s, "Rechnung") { s = it }; Tx(if (r != null) "= " + Calc.fmt(r) else " ", T.title, C.accentInk)
        listOf("sin( cos( tan( sqrt( ^", "7 8 9 ÷ (", "4 5 6 × )", "1 2 3 − pi", "0 , C + ⌫").forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) { row.split(" ").forEach { k -> val n = k[0].isDigit() || k == ","; Box(Modifier.weight(1f).height(48.dp).clip(R12).background(if (n) C.surface2 else C.bg).clickable(role = Role.Button) { s = when (k) { "C" -> ""; "⌫" -> s.dropLast(1); else -> s + k } }.semantics { contentDescription = if (k == "⌫") "Zurück löschen" else k }, Alignment.Center) { Tx(if (k.length > 1) k.removeSuffix("(") else k, T.strong) } } } }
        Pills(listOf(true, false), deg, { if (it) "Grad" else "Bogenmaß" }) { deg = it }
    }
}

@Composable fun TextSheet(t: TextAt, p: Prefs, close: () -> Unit, f: (TextBox?) -> Unit) {
    var s by remember { mutableStateOf(t.t?.text ?: "") }; var b by remember { mutableStateOf(t.t ?: TextBox("", t.x, t.y - 18, p.sp.getFloat("textSize", 30f), p.penColor)) }
    val ok = { p.sp.edit().putFloat("textSize", b.size).apply(); if (s.isBlank()) f(null) else f(TextRender.wrap(b.copy(text = s.trimEnd(), x = b.x.coerceIn(0f, PAGE_W - 60)), PAGE_W - b.x.coerceIn(0f, PAGE_W - 60) - 20)) }
    Sheet("Text", close, 560.dp, { if (t.t != null) Btn("Löschen", bad = true) { f(null) }; Btn("Fertig", true, f = ok) }) {
        Field(s, "Schreib etwas", lines = 3, focus = true) { s = it }
        Pills(listOf(22f, 30f, 42f, 60f), b.size, { when (it) { 22f -> "Klein"; 30f -> "Normal"; 42f -> "Groß"; else -> "Überschrift" } }) { b = b.copy(size = it) }
        Row(Modifier.horizontalScroll(rememberScrollState())) { (Prefs.PEN_COLORS + p.colors.takeLast(4)).distinct().forEach { x -> Dot(Color(x), b.color == x) { b = b.copy(color = x) } } }
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { TextStyle.entries.forEach { x -> Pill(x.label, b.style == x) { b = b.copy(style = x) } }; Pill("Fett", b.bold) { b = b.copy(bold = !b.bold) }; Pill("Unterstrichen", b.underline) { b = b.copy(underline = !b.underline) } }
    }
}

@Composable fun OcrSheet(t: String, close: () -> Unit, f: (String) -> Unit) { var s by remember { mutableStateOf(t) }; val cb = App.it.getSystemService(android.content.ClipboardManager::class.java)
    Sheet("Erkannter Text", close, 520.dp, { Btn("Kopieren", icon = I.copy) { cb.setPrimaryClip(android.content.ClipData.newPlainText("Notes", s)); close(); App.it.hub.toast = "Text kopiert" }; Btn("Handschrift ersetzen", true, on = s.isNotBlank()) { f(s.trim()) } }) { Field(s, "Text", lines = 4) { s = it } } }

@Composable fun ScanSheet(src: Bitmap, close: () -> Unit, f: (Bitmap, Boolean) -> Unit) {
    var m by remember { mutableStateOf(Scan.Mode.DOC) }; var crop by remember { mutableStateOf(true) }; var b by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(m, crop) { b = null; b = withContext(Dispatchers.Default) { runCatching { Scan.process(src, m, crop) }.getOrDefault(src) } }
    Sheet("Scan", close, 600.dp, { Btn("Auf diese Seite", on = b != null) { f(b!!, false) }; Btn("Als neue Seite", true, on = b != null) { f(b!!, true) } }) { Pic(b, Modifier.height(360.dp)); Pills(Scan.Mode.entries, m, { it.label }) { m = it }; Toggle("Rand abschneiden", v = crop) { crop = it } }
}

@Composable fun CardFrom(s: Sel, st: EditorState, book: Book, close: () -> Unit) {
    val repo = App.it.repo; val hub = App.it.hub; var pic by remember { mutableStateOf<Bitmap?>(null) }; var back by remember { mutableStateOf("") }; val front = Clip.front
    LaunchedEffect(Unit) { val p = st.page(s.page) ?: return@LaunchedEffect; pic = withContext(Dispatchers.Default) { PageRenderer(repo.files).snippet(p, s.box) } }
    fun save(a: String, b: String, t: String) { repo.putCard(Card(front = a, back = b, backText = t, subject = book.subject)); st.sel = null; hub.toast = "Karteikarte gespeichert"; close() }
    if (front != null) { LaunchedEffect(pic) { pic?.let { b -> val n = withContext(Dispatchers.IO) { repo.files.put(b) }; Clip.front = null; save(front, n, "") } }; return }
    Sheet("Karteikarte", close, 520.dp, { Btn("Rückseite im Heft umkreisen", on = pic != null) { hub.scope.launchSafe { Clip.front = withContext(Dispatchers.IO) { repo.files.put(pic!!) }; st.sel = null; App.it.prefs.tool = Tool.LASSO.name; close() } }; Btn("Speichern", true, on = pic != null && back.isNotBlank()) { hub.scope.launchSafe { save(withContext(Dispatchers.IO) { repo.files.put(pic!!) }, "", back.trim()) } } }) { Lbl("Vorderseite"); Pic(pic, Modifier.height(170.dp)); Lbl("Rückseite"); Field(back, "Antwort tippen", lines = 2) { back = it } }
}
