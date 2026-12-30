package de.toniammersee.notes.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.toniammersee.notes.App
import de.toniammersee.notes.BuildConfig
import de.toniammersee.notes.core.*
import de.toniammersee.notes.data.*
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.launch

@Composable private fun Sec(t: String, s: String = "", content: @Composable ColumnScope.() -> Unit) = CardBox(Modifier.fillMaxWidth()) { Tx(t, T.head); if (s.isNotEmpty()) Tx(s, color = C.muted, m = Modifier.padding(top = 2.dp)); Spacer(Modifier.height(10.dp)); content() }

@Composable fun Settings(nav: Nav, wide: Boolean) {
    val p = App.it.prefs
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (wide) 32.dp else 18.dp, vertical = if (wide) 26.dp else 14.dp), Arrangement.spacedBy(16.dp)) { Column(Modifier.widthIn(max = 720.dp), Arrangement.spacedBy(16.dp)) {
        Tx("Einstellungen", T.title)
        Account(); UntisBox(nav)
        Sec("Schreiben") {
            Toggle("Nur der Stift schreibt", "Der Finger blättert und zoomt. Geht von selbst an, sobald du den S Pen benutzt.", p.penOnly) { p.penOnly = it; p.penSeen = true }
            Toggle("Formen erkennen", "Halte den Stift am Ende des Strichs kurz still, dann wird aus der Skizze eine saubere Form.", p.holdShape) { p.holdShape = it }
            Toggle("Dunkles Papier", "Schwarze Tinte erscheint hell. PDFs, Export und geteilte Seiten bleiben weiß.", p.darkPaper) { p.darkPaper = it }
        }
        Sec("Suche") { Toggle("Handschrift und PDF durchsuchbar machen", when { p.ocr && Ocr.state == Ocr.State.LOADING -> "Das Sprachmodell wird geladen (etwa 20 MB)."; p.ocr && Ocr.state == Ocr.State.FAILED -> "Das Sprachmodell ließ sich nicht laden. Prüfe deine Internetverbindung."; else -> "Läuft auf dem Gerät, deine Notizen gehen dafür nicht ins Internet." }, p.ocr) { p.ocr = it; if (it) App.it.hub.index() } }
        Sec("Aussehen") { Pills(listOf(0, 1, 2), p.theme, { listOf("Dunkel", "Hell", "Wie das Gerät")[it] }) { p.theme = it }; Spacer(Modifier.height(6.dp)); Toggle("Hamster anzeigen", "Er kommt mit Fell und Kleidung aus Upcurve.", p.hamster) { p.hamster = it } }
        Data(nav)
        Tx("Notes ${BuildConfig.VERSION_NAME}", T.small, C.muted)
    } }
}

@Composable private fun Account() {
    val hub = App.it.hub; val act = LocalContext.current as? Activity; val sc = rememberCoroutineScope(); var m by remember { mutableStateOf("") }; var pw by remember { mutableStateOf("") }; var err by remember { mutableStateOf("") }; var wait by remember { mutableStateOf(false) }; var out by remember { mutableStateOf(false) }
    fun go(f: suspend () -> Unit) { if (wait) return; wait = true; err = ""; sc.launch { try { f(); pw = "" } catch (e: Exception) { err = e.message ?: "Anmeldung fehlgeschlagen." }; wait = false } }
    if (hub.signedIn) Sec("Konto", hub.cloud.email) {
        Tx(when { hub.syncing.isNotEmpty() -> hub.syncing + " …"; hub.syncError.isNotEmpty() -> hub.syncError; hub.lastSync > 0 -> { val n = (System.currentTimeMillis() - hub.lastSync) / 60000; if (n < 1) "Gerade abgeglichen" else if (n < 60) "Vor $n Minuten abgeglichen" else "Zuletzt abgeglichen: " + ago(hub.lastSync) }; else -> "Noch nicht abgeglichen" }, color = if (hub.syncError.isNotEmpty() && hub.syncing.isEmpty()) C.warn else C.fg)
        if (hub.syncNote.isNotEmpty()) Tx(hub.syncNote, T.small, C.warn); Tx("Aufnahmen bleiben auf dem Gerät, sie wären für das Konto zu groß.", T.small, C.muted, Modifier.padding(top = 4.dp, bottom = 12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Btn("Jetzt abgleichen", icon = I.cloud, on = hub.syncing.isEmpty()) { hub.refresh() }; Btn("Abmelden") { out = true } }
    } else Sec("Konto", "Dasselbe wie in Upcurve und im Planer. Damit sind deine Hefte auf Tablet und Handy, und Prüfungen und Hausaufgaben erscheinen hier.") { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val login = { go { hub.signIn(m, pw) } }
        Field(m, "E-Mail", type = KeyboardType.Email) { m = it }; Field(pw, "Passwort", pw = true, done = login) { pw = it }; if (err.isNotEmpty()) Tx(err, T.small, C.bad)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Btn(if (wait) "Moment …" else "Anmelden", true, on = !wait && m.isNotBlank() && pw.isNotBlank(), f = login); Btn("Mit Google", on = !wait) { go { act?.let { a -> googleToken(a)?.let { hub.signInGoogle(it) } } } } }
    } }
    if (out) Ask("Abmelden?", "Deine Hefte bleiben auf diesem Gerät. Neue Änderungen werden erst nach dem nächsten Anmelden abgeglichen.", "Abmelden", close = { out = false }) { hub.signOut() }
}

@Composable private fun UntisBox(nav: Nav) {
    val hub = App.it.hub; val act = LocalContext.current as? Activity; val repo = App.it.repo; var hand by remember { mutableStateOf(false) }; var add by remember { mutableStateOf(false) }
    fun connect(l: Untis.Login?) { if (l == null) hub.toast = "Das ist kein QR-Code von Untis." else nav.work("Stundenplan wird geladen", { hub.connectUntis(l) }) { hub.toast = "Stundenplan verbunden"; if (missing(repo, hub).isNotEmpty()) add = true } }
    Sec("Stundenplan", if (hub.untisOn) "Mit Untis verbunden" else "In WebUntis im Browser: auf dein Profil tippen, „Freigaben“, „Zugriff über Untis Mobile“, „Anzeigen“. Den QR-Code hier scannen.") {
        if (hub.untisError.isNotEmpty()) Tx(hub.untisError, color = C.warn, m = Modifier.padding(bottom = 10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (hub.untisOn) { if (missing(repo, hub).isNotEmpty()) Btn("Fächer übernehmen", true) { add = true }; Btn("Trennen") { hub.disconnectUntis() } }
            else { Btn("QR-Code scannen", true, I.qr) { act?.let { scanQr(it, { e -> hub.toast = e }) { t -> if (t != null) connect(Untis.fromQr(t)) } } }; Btn("Von Hand") { hand = true } }
        }
    }
    if (hand) { var h by remember { mutableStateOf("") }; var s by remember { mutableStateOf("") }; var u by remember { mutableStateOf("") }; var k by remember { mutableStateOf("") }
        Sheet("Untis verbinden", { hand = false }, buttons = { Btn("Verbinden", true) { val l = Untis.login(h, s, u, k); if (l == null) hub.toast = "Prüfe die Angaben. Der Schlüssel besteht aus Buchstaben und den Ziffern 2 bis 7." else { hand = false; connect(l) } } }) { Tx("Die Angaben stehen in WebUntis unter dem QR-Code.", color = C.muted); Field(h, "Server, zum Beispiel neilo.webuntis.com") { h = it }; Field(s, "Schule") { s = it }; Field(u, "Benutzer") { u = it }; Field(k, "Schlüssel") { k = it } } }
    if (add) { val l = missing(repo, hub); Ask("Fächer aus dem Stundenplan anlegen?", l.joinToString(", ") { it.title }, "Anlegen", close = { add = false }) { l.forEach { x -> repo.putSubject(Subject(name = x.title, color = SUBJECT_COLORS[repo.subjects.size % SUBJECT_COLORS.size], untis = x.short, order = repo.subjects.size)) } } }
}
private fun missing(repo: Repo, hub: Hub) = hub.lessons.filter { l -> l.short.isNotEmpty() && repo.subjects.none { Hub.matches(it, l) } }.distinctBy { it.title }

@Composable private fun Data(nav: Nav) {
    val repo = App.it.repo; val hub = App.it.hub; val r = App.it.contentResolver
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { u -> if (u != null) nav.work("Sicherung wird geschrieben", { r.openOutputStream(u)!!.use { Backup.export(repo, it) } }) { hub.toast = "Sicherung gespeichert" } }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) nav.work("Notizen werden übernommen", { r.openInputStream(u)!!.use { Backup.import(repo, it, File(App.it.cacheDir, "import")) } }) { hub.toast = it.toString(); if (it.books > 0) nav.show("") } }
    Sec("Sichern und übernehmen", "Aus der alten Notes-App: dort im Menü „Sicherung“ die ZIP-Datei speichern und hier öffnen. Nichts wird überschrieben.") { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Btn("ZIP öffnen") { load.launch(arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed")) }; Btn("Sicherung speichern") { save.launch("Notes-Sicherung-${LocalDate.now()}.zip") } } }
}
