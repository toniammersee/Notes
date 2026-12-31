package de.toniammersee.notes.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import de.toniammersee.notes.App
import de.toniammersee.notes.core.*
import de.toniammersee.notes.data.*
import de.toniammersee.notes.ink.*
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Zwischenablage für alle Hefte und die vorgemerkte Vorderseite einer Karteikarte */
object Clip { var sel by mutableStateOf<Sel?>(null); var front by mutableStateOf<String?>(null) }

class PaneState(val id: String, val st: EditorState) { var view: InkView? by mutableStateOf(null) }
enum class Panel { PEN, SHAPE, ERASER, SEL, INSERT, MORE, PAGE, PAGES, AUDIO, PAPER, TABLE, FORMULA, GRAPH, CALC, NAME, SPLIT, COLOR, CARD, WIPE }
class TextAt(val page: String, val x: Float, val y: Float, val t: TextBox?)

@Composable fun Editor(nav: Nav) = BoxWithConstraints(Modifier.fillMaxSize().background(C.bg)) {
    val wide = maxWidth >= 720.dp; val repo = App.it.repo; val hub = App.it.hub; val prefs = App.it.prefs; val c = C
    val panes = remember { mutableStateMapOf<Int, PaneState>() }; var active by remember { mutableIntStateOf(0) }; var panel by remember { mutableStateOf<Panel?>(null) }; var text by remember { mutableStateOf<TextAt?>(null) }; var scan by remember { mutableStateOf<Bitmap?>(null) }; var ocr by remember { mutableStateOf<Pair<Sel, String>?>(null) }
    val ids = nav.open.toList(); if (active >= ids.size) active = 0
    // Schmal ist kein Platz für zwei Hefte: dann nur das zuletzt benutzte
    val shown = if (wide) ids.indices.toList() else listOf(active)
    val pane = panes[active]?.takeIf { it.id == ids.getOrNull(active) }; val st = pane?.st; val v = pane?.view; val book = repo.book(ids.getOrElse(active) { "" })
    val close = { panes.values.forEach { it.st.save() }; Audio.stopPlay(); nav.open.clear() }
    BackHandler { if (st?.sel != null) st.sel = null else close() }
    LaunchedEffect(hub.pulled) { panes.values.forEach { it.st.reload() } }
    DisposableEffect(Unit) { val f = { panes.values.forEach { it.st.save() } }; hub.flush += f; onDispose { f(); hub.flush -= f } }

    val page = st?.pages?.getOrNull(v?.cur ?: 0)
    fun insert(n: Insert) { val p = page ?: return; val s0 = Sel(p.id, n.strokes, n.texts); val o = v?.center() ?: return; prefs.tool = Tool.LASSO.name; st.add(s0.moved(Xf(0f, 0f, 0f, (o.y - s0.box.cy).coerceIn(-s0.box.t + 20, maxOf(0f, p.h - s0.box.b - 20))))) }
    fun insert(b: Bitmap, part: Float = .6f) { val p = page ?: return; val o = v?.center() ?: return; nav.work("Bild wird eingefügt", { repo.place(b, p.h, part) }) { i -> prefs.tool = Tool.LASSO.name; st.add(Sel(p.id, images = listOf(i.copy(x = o.x - i.w / 2, y = (o.y - i.h / 2).coerceIn(0f, maxOf(0f, p.h - i.h)))))) } }
    fun paste() { val s0 = Clip.sel ?: return; val p = page ?: return; val o = v?.center() ?: return; prefs.tool = Tool.LASSO.name; st.add(s0.moved(Xf(0f, 0f, o.x - s0.box.cx, o.y - s0.box.cy), p.id)) }
    fun newPage(after: Int) { val s = st ?: return; val l = s.pages[after.coerceIn(s.pages.indices)]; s.addPages(after + 1, listOf(Page(paper = if (l.pdf != null) enumOr(prefs.paper, Paper.GRID) else l.paper))); v?.post { v.goTo(after + 1) } }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) nav.work("Bild wird geladen", { repo.bitmapOf(u) ?: throw Exception("Das Bild lässt sich nicht lesen.") }) { insert(it) } }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) nav.work("PDF wird importiert", { repo.pdfPages(u) }) { l -> val at = (v?.cur ?: 0) + 1; st?.addPages(at, l); v?.post { v.goTo(at) } } }
    var shot by remember { mutableStateOf<Uri?>(null) }
    val cam = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> val u = shot; if (ok && u != null) nav.work("Foto wird geladen", { repo.bitmapOf(u) ?: throw Exception("Das Foto lässt sich nicht lesen.") }) { scan = it } }
    fun record() { val b = book ?: return; runCatching { Audio.record(App.it, File(repo.audioDir, b.id)) }.onFailure { hub.toast = it.message!! }; panel = null }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) record() else hub.toast = "Ohne Mikrofon-Erlaubnis geht keine Aufnahme. Du kannst sie in den Android-Einstellungen geben." }

    val done = { panel = null }
    val use = { t: Tool -> prefs.tool = t.name; if (t != Tool.LASSO) st?.sel = null }
    val tools: @Composable () -> Unit = {
        listOf(Triple(Tool.PEN, I.pen, "Stift"), Triple(Tool.MARKER, I.marker, "Marker"), Triple(Tool.ERASER, I.eraser, "Radierer"), Triple(Tool.LASSO, I.lasso, "Auswählen"), Triple(Tool.TEXT, I.text, "Text"), Triple(Tool.SHAPE, I.shape, "Formen"), Triple(Tool.LASER, I.laser, "Laserpointer"), Triple(Tool.HAND, I.hand, "Blättern")).forEach { (t, i, n) ->
            // Formen und Laser stehen nur in der Zeile, solange sie benutzt werden; Blättern nur ohne Stift
            val on = prefs.tool == t.name; if (on || t !in listOf(Tool.SHAPE, Tool.LASER) && (t != Tool.HAND || !prefs.penOnly)) IBtn(i, n, on, color = C.muted, size = 42.dp) { if (on && t in listOf(Tool.PEN, Tool.MARKER, Tool.SHAPE)) panel = Panel.PEN else if (on && t == Tool.ERASER) panel = Panel.ERASER else use(t) } }
    }
    val options: @Composable () -> Unit = { Options(st, prefs, wide, panel, { panel = it }, ::paste) { ocr = it } }
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        BoxWithConstraints(Modifier.fillMaxWidth().background(C.bg)) { val mid = maxWidth >= 1000.dp
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    IBtn(I.back, "Zurück", f = close)
                    // Hochkant auf dem Tablet geht der Platz an die Werkzeuge
                    if (mid || !wide) Box(Modifier.weight(1f, false).clip(R12).clickable(role = Role.Button) { panel = Panel.NAME }.heightIn(min = 44.dp).padding(horizontal = 8.dp), Alignment.CenterStart) { Tx(book?.title ?: "", T.strong, lines = 1) }
                    if (st != null) Box(Modifier.clip(R12).clickable(role = Role.Button) { panel = Panel.PAGES }.semantics { contentDescription = "Seitenübersicht" }.heightIn(min = 44.dp).padding(horizontal = 8.dp), Alignment.Center) { Tx("${(v?.cur ?: 0) + 1}/${st.pages.size}", T.small, C.muted, lines = 1) }
                }
                if (wide) { tools(); Sep(); Row(Modifier.widthIn(min = 190.dp), verticalAlignment = Alignment.CenterVertically) { options() } }
                Row(if (mid) Modifier.weight(1f) else Modifier, Arrangement.End, Alignment.CenterVertically) {
                    if (Audio.recording != null) RecChip { Audio.stopRecord(App.it); hub.toast = "Aufnahme gespeichert" }
                    IBtn(I.undo, "Rückgängig", on = (st?.undoN ?: 0) > 0) { st?.undo() }; IBtn(I.redo, "Wiederholen", on = (st?.redoN ?: 0) > 0) { st?.redo() }
                    Box { IBtn(I.plus, "Einfügen") { panel = Panel.INSERT }
                        Drop(panel == Panel.INSERT, done, 280.dp) {
                            Item(I.pages, "Neue Seite") { done(); newPage(v?.cur ?: 0) }; if (Clip.sel != null) Item(I.copy, "Kopiertes einfügen") { done(); paste() }; Line()
                            Item(I.shape, "Formen") { done(); use(Tool.SHAPE) }; Item(I.table, "Tabelle") { panel = Panel.TABLE }
                            Item(I.camera, "Blatt oder Tafel scannen") { done(); val u = FileProvider.getUriForFile(App.it, App.it.packageName + ".files", File(shareDir(), "foto.jpg")); shot = u; runCatching { cam.launch(u) }.onFailure { hub.toast = "Keine Kamera-App gefunden." } }
                            Item(I.image, "Bild") { done(); pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }; Item(I.pdf, "PDF-Seiten") { done(); pdf.launch(arrayOf("application/pdf")) }; Line()
                            Item(I.formula, "Formel") { panel = Panel.FORMULA }; Item(I.graph, "Funktionsgraph") { panel = Panel.GRAPH }; Item(I.calc, "Taschenrechner") { panel = Panel.CALC }
                        } }
                    Box { IBtn(I.more, "Mehr") { panel = Panel.MORE }
                        Drop(panel == Panel.MORE, done, 280.dp) {
                            Item(I.ruler, if (v?.rulerOn == true) "Geodreieck weglegen" else "Geodreieck") { done(); v?.toggleRuler() }; Item(I.laser, "Laserpointer") { done(); use(Tool.LASER) }
                            if (Audio.recording == null) Item(I.mic, "Aufnahmen") { panel = Panel.AUDIO }
                            if (wide) Item(I.split, if (ids.size > 1) "Zweites Heft schließen" else "Zweites Heft daneben") { if (ids.size > 1) { done(); panes[1 - active]?.st?.save(); nav.open.removeAt(1 - active); panes.clear(); active = 0 } else panel = Panel.SPLIT }
                            Item(I.check, "Hausaufgabe eintragen") { done(); nav.homework = book?.subject ?: "" }; Line()
                            Item(I.book, "Diese Seite …") { panel = Panel.PAGE }; if (book != null && st != null) Item(I.share, "Heft als PDF teilen") { done(); nav.sharePdf(book.title, st.pages) }; Line()
                            Item(I.moon, if (prefs.darkPaper) "Helles Papier" else "Dunkles Papier") { done(); prefs.darkPaper = !prefs.darkPaper }
                            Item(I.hand, if (prefs.penOnly) "Mit dem Finger schreiben" else "Nur mit dem Stift schreiben") { done(); prefs.penOnly = !prefs.penOnly; prefs.penSeen = true; if (prefs.tool == Tool.HAND.name) prefs.tool = Tool.PEN.name }
                        } }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.line))
        Row(Modifier.weight(1f).fillMaxWidth()) {
            shown.forEach { k -> val id = ids.getOrNull(k) ?: return@forEach
                if (k == 1 && shown.size > 1) Box(Modifier.width(1.dp).fillMaxHeight().background(C.line))
                key(id, k) { Box(Modifier.weight(1f).fillMaxHeight()) {
                    var ps by remember { mutableStateOf<PaneState?>(null) }
                    LaunchedEffect(Unit) {
                        // Dasselbe Heft zweimal offen: beide Ansichten teilen sich einen Stand
                        val s = panes.values.firstOrNull { it.id == id }?.st ?: withContext(Dispatchers.IO) { repo.book(id)?.pages?.mapNotNull { repo.page(it) }.orEmpty() }.let { l -> EditorState(repo, id, l.ifEmpty { listOf(Page(paper = repo.book(id)?.paper ?: Paper.GRID)) }) }
                        ps = PaneState(id, s).also { panes[k] = it }
                    }
                    ps?.let { q -> Pane(q, nav, { active = k }, { text = it }, { newPage(q.st.pages.size - 1) }) }
                    if (shown.size > 1 && active == k) Box(Modifier.fillMaxWidth().height(2.dp).background(C.accent))
                } } }
        }
        if (Audio.playing != null) PlayBar()
        if (!wide) { Box(Modifier.fillMaxWidth().height(1.dp).background(C.line)); Row(Modifier.fillMaxWidth().background(C.bg).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 5.dp), Arrangement.Center, Alignment.CenterVertically) { tools(); Sep(); options() } }
    }

    if (st != null && page != null && book != null) when (panel) {
        Panel.COLOR -> ColorSheet(st.sel?.strokes?.firstOrNull()?.color ?: prefs.penColor, done) { if (st.sel != null) st.recolor(it) else prefs.color(it) }
        Panel.PAGE -> Sheet("Seite ${(v?.cur ?: 0) + 1}", done, 400.dp) { Column {
            Item(if (page.mark) I.markOn else I.mark, if (page.mark) "Lesezeichen entfernen" else "Lesezeichen setzen") { done(); st.edit(page.id) { it.copy(mark = !it.mark) } }
            if (page.pdf == null) Item(I.book, "Papier ändern") { panel = Panel.PAPER }
            Item(I.image, "Als Bild teilen") { done(); nav.work("Bild wird erstellt", { val f = File(shareDir(), fileName(book.title) + ".png"); val b = PageRenderer(repo.files).bitmap(page, false, 2000); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; f }) { shareFile(it, "image/png") } }
            Item(I.eraser, "Seite leeren", bad = true) { panel = Panel.WIPE }; Item(I.trash, "Seite löschen", bad = true) { done(); st.removePages(setOf(page.id)); hub.toast = "Seite gelöscht. Mit Rückgängig kommt sie wieder." }
        } }
        Panel.WIPE -> Ask("Seite leeren?", "Alles auf dieser Seite wird entfernt. Mit Rückgängig kommt es wieder.", "Leeren", true, done) { st.sel = null; st.edit(page.id) { it.copy(strokes = emptyList(), texts = emptyList(), images = emptyList()) } }
        Panel.PAPER -> Sheet("Papier", done, 540.dp) { var all by remember { mutableStateOf(false) }; PaperPick(page.paper) { n -> st.commit(st.pages.map { if (it.pdf == null && (all || it.id == page.id)) it.copy(paper = n) else it }); prefs.paper = n.name; done() }; Toggle("Für alle Seiten im Heft", v = all) { all = it } }
        Panel.PAGES -> PagesSheet(st, v?.cur ?: 0, nav, book, done) { i -> done(); v?.goTo(i) }
        Panel.AUDIO -> AudioSheet(File(repo.audioDir, book.id), done) { if (ContextCompat.checkSelfPermission(App.it, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) record() else mic.launch(Manifest.permission.RECORD_AUDIO) }
        Panel.TABLE -> TableSheet(done) { r, k -> insert(table(r, k, 0xFF111111.toInt())) }; Panel.FORMULA -> FormulaSheet(done) { insert(it, .4f) }; Panel.GRAPH -> GraphSheet(done) { insert(it) }
        Panel.CALC -> CalcSheet(done) { s -> insert(Insert(emptyList(), listOf(TextBox(s, 120f, 0f, 30f, prefs.penColor)))) }
        Panel.NAME -> { st.save(); BookMenu(repo.book(book.id)!!, nav, done) }
        Panel.SPLIT -> Sheet("Daneben öffnen", done, 460.dp) { Column { repo.books.filter { it.trash == 0L }.sortedByDescending { it.edited }.take(30).forEach { b -> Row(Modifier.fillMaxWidth().clip(R12).clickable { done(); nav.open += b.id }.padding(10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Tx(b.title, T.strong, m = Modifier.weight(1f), lines = 1); Tx(if (b.id == book.id) "Dieses Heft" else ago(b.edited), T.small, C.muted) } } } }
        Panel.CARD -> st.sel?.let { s -> CardFrom(s, st, book, done) } ?: done()
        else -> {}
    }
    text?.let { t -> TextSheet(t, prefs, { text = null }) { n -> text = null; st?.edit(t.page) { p -> p.copy(texts = if (t.t == null) p.texts + listOfNotNull(n) else p.texts.mapNotNull { if (it == t.t) n else it }) } } }
    scan?.let { ScanSheet(it, { scan = null }) { b, whole -> scan = null; if (!whole) insert(b) else { val at = (v?.cur ?: 0) + 1; nav.work("Seite wird angelegt", { Page(paper = Paper.BLANK, images = listOf(repo.place(b, PAGE_H, .96f))) }) { st?.addPages(at, listOf(it)); v?.post { v.goTo(at) } } } } }
    ocr?.let { (s, t) -> OcrSheet(t, { ocr = null }) { n -> ocr = null; val lines = n.split("\n").size; st?.let { x -> x.replace(s, Sel(s.page, texts = listOf(TextRender.wrap(TextBox(n, s.box.l, s.box.t, (s.box.h / lines / 1.25f).coerceIn(20f, 60f), s.strokes.firstOrNull()?.color ?: 0xFF111111.toInt()), PAGE_W - s.box.l - 30)))) } } }
}

@Composable private fun Pane(p: PaneState, nav: Nav, touch: () -> Unit, text: (TextAt) -> Unit, add: () -> Unit) {
    val prefs = App.it.prefs; val desk = C.bg.toArgb(); val muted = C.muted.toArgb(); val dark = prefs.darkPaper; val st = p.st; val sel = st.sel; val tool = prefs.tool
    AndroidView({ ctx -> InkView(ctx, st, prefs).apply { layoutParams = ViewGroup.LayoutParams(-1, -1); val r = { refresh() }; st.views += r; tag = r; contentDescription = "Schreibfläche"
        nav.startPage.remove(p.id)?.let { pg -> goTo(st.index(pg)) }; p.view = this } },
        Modifier.fillMaxSize(), onRelease = { v -> @Suppress("UNCHECKED_CAST") (v.tag as? () -> Unit)?.let { st.views -= it }; v.release(); if (p.view === v) p.view = null }) { v ->
        v.desk = desk; v.muted = muted; v.dark = dark; v.onTouch = touch; v.onText = { a, b, c, d -> text(TextAt(a, b, c, d)) }; v.onAddPage = add
        v.onRecordingAt = { t -> Audio.playing?.let { x -> val all = Audio.takes(x.file.parentFile!!); all.lastOrNull { it.start <= t }?.let { Audio.play(it, maxOf(0, (t - it.start).toInt() - 1500)) } } }
        sel.hashCode(); tool.hashCode(); v.invalidate()
    }
}

// ------------------------------------------------------------------------------------------ Rechts neben den Werkzeugen
/** Nur das, was zum gewählten Werkzeug oder zur Auswahl gehört. Alles Weitere steckt im Fenster darunter. */
@Composable private fun Options(st: EditorState?, prefs: Prefs, wide: Boolean, panel: Panel?, open: (Panel?) -> Unit, paste: () -> Unit, toText: (Pair<Sel, String>) -> Unit) {
    val sel = st?.sel; val hub = App.it.hub; val done = { open(null) }
    if (sel != null) {
        val copy = { Clip.sel = sel; hub.toast = "Kopiert" }
        if (wide) { if (sel.images.isEmpty()) IBtn(I.palette, "Farbe") { open(Panel.COLOR) }; IBtn(I.copy, "Kopieren", f = copy) }
        IBtn(I.trash, "Löschen") { st.delete() }
        Box { IBtn(I.down, "Mehr zur Auswahl") { open(Panel.SEL) }
            Drop(panel == Panel.SEL, done, 250.dp) {
                Item(I.cards, if (Clip.front != null) "Als Rückseite nehmen" else "Karteikarte") { open(Panel.CARD) }
                if (!wide) { if (sel.images.isEmpty()) Item(I.palette, "Farbe") { open(Panel.COLOR) }; Item(I.copy, "Kopieren") { done(); copy() } }
                Item(I.plus, "Doppeln") { done(); st.duplicate() }
                if (sel.strokes.isNotEmpty()) {
                    Item(I.text, "In Text umwandeln") { done(); hub.toast = "Handschrift wird gelesen"; hub.scope.launchSafe { val t = if (Ocr.prepare()) withContext(Dispatchers.Default) { Ocr.ink(sel.strokes) } else null; if (t.isNullOrBlank()) hub.toast = if (Ocr.state == Ocr.State.FAILED) "Das Sprachmodell ließ sich nicht laden. Beim ersten Mal brauchst du Internet." else "Hier wurde kein Text erkannt." else { hub.toast = ""; toText(sel to t) } } }
                    Item(I.wave, "Glätten") { done(); st.replace(sel, Sel(sel.page, sel.strokes.map { it.smoothed() }, sel.texts, sel.images)) }
                    Item(I.minus, "Gerade ausrichten") { done(); val a = lineAngle(sel.strokes); if (a == null || kotlin.math.abs(a) < .003f) hub.toast = "Das steht schon gerade." else st.replace(sel, sel.moved(Xf(sel.box.cx, sel.box.cy, angle = -a))) }
                }
                Item(I.share, "Als Bild teilen") { done(); st.page(sel.page)?.let { p -> hub.scope.launchSafe { val f = withContext(Dispatchers.IO) { File(shareDir(), "Ausschnitt.png").also { f -> f.outputStream().use { PageRenderer(App.it.repo.files).snippet(p, sel.box, 1600).compress(Bitmap.CompressFormat.PNG, 100, it) } } }; shareFile(f, "image/png") } } }
            } }
        return
    }
    when (val tool = enumOr(prefs.tool, Tool.PEN)) {
        Tool.PEN, Tool.SHAPE, Tool.MARKER -> { val mark = tool == Tool.MARKER; val cur = if (mark) prefs.markColor else prefs.penColor
            if (tool == Tool.SHAPE) Box { Flat(enumOr(prefs.shape, Shape.LINE).label, "Form wählen") { open(Panel.SHAPE) }; Drop(panel == Panel.SHAPE, done, 200.dp) { Shape.entries.forEach { x -> Pick(x.label, prefs.shape == x.name) { prefs.shape = x.name; done() } } } }
            if (wide) prefs.quick().forEach { x -> Dot(Color(x), cur == x, 22.dp, if (mark) "Markerfarbe" else "Stiftfarbe") { prefs.color(x) } }
            Box { if (wide) Flat(mm(if (mark) prefs.markWidth * Prefs.MARK_FACTOR else prefs.penWidth), "Stift einstellen") { open(Panel.PEN) } else Dot(Color(cur), false, 24.dp, "Stift einstellen") { open(Panel.PEN) }
                Drop(panel == Panel.PEN, done, 288.dp, 6.dp) { PenPanel(prefs) { open(Panel.COLOR) } } }
        }
        Tool.ERASER -> Box { if (wide) Flat(if (prefs.eraserFine) "Nur berührte Stelle" else "Ganzer Strich", "Radierer einstellen") { open(Panel.ERASER) } else IBtn(I.down, "Radierer einstellen", color = C.muted) { open(Panel.ERASER) }
            Drop(panel == Panel.ERASER, done, 260.dp, 6.dp) { Column(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(10.dp)) { Pills(listOf(false, true), prefs.eraserFine, { if (it) "Nur berührte Stelle" else "Ganzer Strich" }) { prefs.eraserFine = it }; Lbl("Größe"); Pills(listOf(7f, 14f, 26f), prefs.eraser, { when (it) { 7f -> "Klein"; 14f -> "Mittel"; else -> "Groß" } }) { prefs.eraser = it } } } }
        Tool.LASSO -> { if (Clip.sel != null) Flat("Einfügen", "Kopiertes einfügen", paste); if (Clip.front != null) Flat("Rückseite umkreisen", "Karteikarte abbrechen") { Clip.front = null } }
        Tool.LASER -> listOf(0xFFFF1744, 0xFF00E676, 0xFF2979FF, 0xFFFFEA00).forEach { x -> Dot(Color(x), prefs.laser == x.toInt(), 22.dp, "Laserfarbe") { prefs.laser = x.toInt() } }
        Tool.TEXT, Tool.HAND -> {}
    }
}
@Composable private fun Flat(s: String, label: String, f: () -> Unit) = Box(Modifier.clip(R12).clickable(role = Role.Button, onClick = f).semantics { contentDescription = label }.heightIn(min = 44.dp).padding(horizontal = 10.dp), Alignment.Center) { Tx(s, T.small.copy(fontSize = 14.sp), C.fg, lines = 1) }
@Composable private fun Sep() = Box(Modifier.padding(horizontal = 8.dp).size(1.dp, 24.dp).background(C.line))
fun CoroutineScope.launchSafe(f: suspend () -> Unit) { launch { try { f() } catch (e: Exception) { App.it.hub.toast = e.message ?: "Das hat nicht geklappt." } } }

@Composable private fun RecChip(stop: () -> Unit) { val t0 = remember { System.currentTimeMillis() }; var s by remember { mutableLongStateOf(0) }; LaunchedEffect(Unit) { while (true) { s = (System.currentTimeMillis() - t0) / 1000; delay(500) } }
    Row(Modifier.clip(R12).background(C.bad).clickable(role = Role.Button, onClick = stop).semantics { contentDescription = "Aufnahme beenden" }.heightIn(min = 38.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Ic(I.stop, Color(0xFF1B0A0C), 16.dp); Tx("%d:%02d".format(s / 60, s % 60), T.strong, Color(0xFF1B0A0C)) } }
@Composable private fun PlayBar() = Row(Modifier.fillMaxWidth().background(C.surface).padding(horizontal = 10.dp, vertical = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    IBtn(if (Audio.paused) I.play else I.pause, if (Audio.paused) "Weiter" else "Pause") { Audio.toggle() }; Tx("%d:%02d".format(Audio.pos / 60000, Audio.pos / 1000 % 60), T.small, C.muted)
    Slider(Audio.pos.toFloat(), { Audio.seek(it.toInt()) }, Modifier.weight(1f), valueRange = 0f..maxOf(1f, Audio.length.toFloat()), colors = SliderDefaults.colors(thumbColor = C.accent, activeTrackColor = C.accent, inactiveTrackColor = C.surface2)); IBtn(I.close, "Wiedergabe beenden") { Audio.stopPlay() } }
