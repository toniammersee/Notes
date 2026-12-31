package de.toniammersee.notes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.toniammersee.notes.App
import de.toniammersee.notes.core.*

private val HJ = listOf("12/1", "12/2", "13/1", "13/2")

@Composable fun GradesView(wide: Boolean) {
    val repo = App.it.repo; var d by remember(App.it.hub.pulled) { mutableStateOf(repo.grades.load()) }; var edit by remember { mutableIntStateOf(-2) }; var opt by remember { mutableStateOf(false) }
    fun save(n: GradeData) { d = n; repo.grades.save(n); App.it.prefs.sp.edit().putLong("gradesTs", System.currentTimeMillis()).apply(); repo.onChange() }
    val r = Grades.compute(d)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (wide) 40.dp else 18.dp, vertical = if (wide) 26.dp else 14.dp), Arrangement.spacedBy(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Tx("Noten", T.title, m = Modifier.weight(1f)); IBtn(I.gear, "Berechnung einstellen", color = C.muted) { opt = true }; Btn("Fach", icon = I.plus) { edit = -1 } }
        if (r.entered > 0) CardBox(Modifier.fillMaxWidth()) {
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
                Tx(Grades.fmt(r.note), T.hero, if (r.passed) C.accentInk else C.bad)
                Column(Modifier.weight(1f)) { Tx("So stünde dein Abi gerade", T.strong); Tx("${Grades.fmt0(r.total)} von 900 Punkten, Schnitt ${Grades.fmt(r.avg)} Punkte.", color = C.muted); val gap = Grades.pointsFor(d.target) - r.total; Tx(if (gap <= 0) "Dein Ziel ${Grades.fmt(d.target)} ist drin." else "Für ${Grades.fmt(d.target)} fehlen ${Grades.fmt0(gap)} Punkte.", color = if (gap <= 0) C.good else C.muted) }
            }
            r.hints.forEach { Tx(it.replace(" – ", ", "), T.small, C.muted, Modifier.padding(top = 8.dp)) }
        }
        if (d.subjects.isEmpty()) Empty("Noch keine Noten", "Leg deine Fächer an und trag Halbjahrespunkte oder einzelne Leistungen ein.") { if (repo.subjects.isNotEmpty()) Btn("Meine Fächer übernehmen", true) { save(d.copy(subjects = repo.subjects.map { GradeSubject(it.name) })) } }
        else CardBox(Modifier.fillMaxWidth(), 8.dp) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) { Tx("", m = Modifier.weight(if (wide) 2f else 1.5f)); (HJ + "Abi").forEach { Tx(it, T.small.copy(textAlign = TextAlign.Center), C.muted, Modifier.weight(1f), 1) } }
            d.subjects.forEachIndexed { i, s -> Row(Modifier.clip(R12).clickable { edit = i }.heightIn(min = 48.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Tx(s.name, T.strong, m = Modifier.weight(if (wide) 2f else 1.5f), lines = 1)
                (0..4).forEach { k -> val v = if (k < 4) s.effective(k, d.kWeight) else if (s.abi) s.exam else -2; Tx(if (v >= 0) "$v" else if (v == -2) "" else "–", T.strong.copy(textAlign = TextAlign.Center), when { v < 0 -> C.muted; v < 5 -> C.bad; v >= 13 -> C.good; else -> C.fg }, Modifier.weight(1f)) } } }
        }
    }
    if (edit >= -1) GradeSheet(d.subjects.getOrNull(edit), d.kWeight, { edit = -2 }) { n -> val l = d.subjects.toMutableList(); if (n == null) l.removeAt(edit) else if (edit < 0) l += n else l[edit] = n; save(d.copy(subjects = l)); edit = -2 }
    if (opt) Sheet("Berechnung", { opt = false }) {
        Lbl("Ziel"); Num(Grades.fmt(d.target), { save(d.copy(target = maxOf(1.0, Math.round(d.target * 10 - 1) / 10.0))) }) { save(d.copy(target = minOf(4.0, Math.round(d.target * 10 + 1) / 10.0))) }
        Lbl("Anteil der Klausuren an der Halbjahresnote"); Num("${d.kWeight} %", { save(d.copy(kWeight = maxOf(0, d.kWeight - 5))) }) { save(d.copy(kWeight = minOf(100, d.kWeight + 5))) }
        Toggle("Abiturfächer doppelt zählen", "Je nach Bundesland und Regelung verschieden", d.doubleAbi) { save(d.copy(doubleAbi = it)) }
        Tx("Eine Hochrechnung zur Orientierung, keine offizielle Berechnung.", T.small, C.muted)
    }
}
@Composable private fun Num(s: String, down: () -> Unit, up: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) { IBtn(I.minus, "Weniger", f = down); Tx(s, T.head.copy(textAlign = TextAlign.Center), m = Modifier.width(84.dp)); IBtn(I.plus, "Mehr", f = up) }
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun Points(v: Int, f: (Int) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { (0..15).forEach { p -> Box(Modifier.size(44.dp).clip(R12).background(if (p == v) C.accent else Color.Transparent).border(1.dp, if (p == v) C.accent else C.line, R12).clickable { f(if (p == v) -1 else p) }, Alignment.Center) { Tx("$p", T.strong, if (p == v) C.accentFg else C.fg) } } }

@Composable private fun GradeSheet(s: GradeSubject?, kw: Int, close: () -> Unit, save: (GradeSubject?) -> Unit) {
    var x by remember { mutableStateOf(s ?: GradeSubject("")) }; var h by remember { mutableIntStateOf((0..3).lastOrNull { x.effective(it, kw) >= 0 } ?: 0) }; var type by remember { mutableIntStateOf(0) }
    Sheet(if (s == null) "Neues Fach" else s.name, close, 540.dp, { if (s != null) Btn("Löschen", bad = true) { save(null) }; Btn("Speichern", true, on = x.name.isNotBlank()) { save(x.copy(name = x.name.trim())) } }) {
        Field(x.name, "Fach", focus = s == null) { x = x.copy(name = it) }
        Pills(HJ.indices.toList(), h, { HJ[it] }) { h = it }
        val e = x.entries.getOrElse(h) { emptyList() }; fun put(n: List<GradeEntry>) { x = x.copy(entries = List(4) { if (it == h) n else x.entries.getOrElse(it) { emptyList() } }) }
        if (e.isEmpty()) { Lbl("Halbjahrespunkte"); Points(x.hj[h]) { v -> x = x.copy(hj = x.hj.mapIndexed { i, o -> if (i == h) v else o }) } }
        else { Tx("Halbjahr ${HJ[h]}: ${x.effective(h, kw)} Punkte", T.head); e.forEachIndexed { i, g -> Row(verticalAlignment = Alignment.CenterVertically) { Tx("${ENTRY_TYPES[g.type]}: ${g.points} Punkte", m = Modifier.weight(1f)); IBtn(I.trash, "Entfernen", color = C.muted) { put(e.filterIndexed { k, _ -> k != i }) } } } }
        Lbl("Einzelne Leistung dazu"); Pills(ENTRY_TYPES.indices.toList(), type, { ENTRY_TYPES[it] }) { type = it }; Points(-1) { v -> if (v >= 0) put(e + GradeEntry(type, v)) }
        Toggle("Abiturfach", v = x.abi) { x = x.copy(abi = it) }; if (x.abi) { Lbl("Abiturprüfung"); Points(x.exam) { x = x.copy(exam = it) } }
    }
}
