package de.toniammersee.notes.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

val R12 = RoundedCornerShape(10.dp)
val R16 = RoundedCornerShape(12.dp)

@Composable fun Tx(s: String, style: TextStyle = T.body, color: Color = C.fg, m: Modifier = Modifier, lines: Int = Int.MAX_VALUE) = Text(s, m, color, style = style, maxLines = lines, overflow = TextOverflow.Ellipsis)
@Composable fun Ic(i: ImageVector, color: Color = C.fg, size: Dp = 22.dp, m: Modifier = Modifier) = Icon(i, null, m.size(size), color)

/** Knopf mit Text. [main] = die eine wichtige Aktion, sonst zurückhaltend. */
@Composable fun Btn(s: String, main: Boolean = false, icon: ImageVector? = null, bad: Boolean = false, on: Boolean = true, m: Modifier = Modifier, f: () -> Unit) {
    val fg = when { main -> C.accentFg; bad -> C.bad; else -> C.fg }.copy(alpha = if (on) 1f else .45f)
    Row(m.clip(R12).background(if (main) C.accent.copy(alpha = if (on) 1f else .4f) else Color.Transparent).border(1.dp, if (main) Color.Transparent else C.edge.copy(alpha = if (on) 1f else .45f), R12).clickable(on, role = Role.Button, onClick = f).heightIn(min = 44.dp).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.Center, Alignment.CenterVertically) {
        if (icon != null) { Ic(icon, fg, 19.dp); Spacer(Modifier.width(8.dp)) }
        Tx(s, T.strong, fg, lines = 2)
    }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable fun IBtn(i: ImageVector, label: String, sel: Boolean = false, on: Boolean = true, color: Color? = null, size: Dp = 44.dp, m: Modifier = Modifier, long: (() -> Unit)? = null, f: () -> Unit) =
    Box(m.size(size).clip(R12).background(if (sel) C.surface2 else Color.Transparent).border(1.dp, if (sel) C.edge else Color.Transparent, R12).combinedClickable(on, role = Role.Button, onLongClick = long, onClick = f).semantics { contentDescription = label; selected = sel }, Alignment.Center) { Ic(i, (if (sel) C.accentInk else color ?: C.fg).copy(alpha = if (on) 1f else .3f)) }

@Composable fun Pill(s: String, sel: Boolean, icon: ImageVector? = null, m: Modifier = Modifier, f: () -> Unit) =
    Row(m.clip(R12).background(if (sel) C.surface2 else Color.Transparent).border(1.dp, if (sel) C.edge else C.line, R12).clickable(role = Role.Button, onClick = f).semantics { selected = sel }.heightIn(min = 40.dp).padding(horizontal = 14.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
        if (icon != null) Ic(icon, if (sel) C.accentInk else C.fg, 18.dp); Tx(s, T.strong, if (sel) C.accentInk else C.fg, lines = 1)
    }
@OptIn(ExperimentalLayoutApi::class)
@Composable fun <X> Pills(l: List<X>, sel: X, name: (X) -> String, f: (X) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { l.forEach { x -> Pill(name(x), x == sel) { f(x) } } }

@Composable fun Field(v: String, hint: String, m: Modifier = Modifier, lines: Int = 1, focus: Boolean = false, pw: Boolean = false, type: KeyboardType = KeyboardType.Text, icon: ImageVector? = null, low: Boolean = false, done: (() -> Unit)? = null, f: (String) -> Unit) {
    var on by remember { mutableStateOf(false) }; val fr = remember { FocusRequester() }
    if (focus) LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    BasicTextField(v, f, m.fillMaxWidth().focusRequester(fr).onFocusChanged { on = it.isFocused }.semantics { contentDescription = hint }, textStyle = T.body.copy(color = C.fg), singleLine = lines == 1, minLines = lines, maxLines = if (lines == 1) 1 else 12, cursorBrush = SolidColor(C.accent),
        visualTransformation = if (pw) PasswordVisualTransformation() else VisualTransformation.None, keyboardOptions = KeyboardOptions(keyboardType = if (pw) KeyboardType.Password else type, imeAction = if (lines == 1) ImeAction.Done else ImeAction.Default), keyboardActions = KeyboardActions(onDone = { done?.invoke() }),
        decorationBox = { inner -> Row(Modifier.clip(R12).background(C.bg).border(1.dp, if (on) C.accent else C.line, R12).heightIn(min = if (low) 40.dp else 46.dp).padding(horizontal = if (low) 12.dp else 14.dp, vertical = if (low) 8.dp else 11.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { if (icon != null) Ic(icon, C.muted, 19.dp); Box(Modifier.weight(1f)) { if (v.isEmpty()) Tx(hint, T.body, C.muted, lines = 1); inner() } } })
}

@Composable fun Toggle(s: String, note: String = "", v: Boolean, f: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().clip(R12).clickable(role = Role.Switch) { f(!v) }.padding(vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { Tx(s, T.strong); if (note.isNotEmpty()) Tx(note, T.small, C.muted) }
    Switch(v, f, colors = SwitchDefaults.colors(checkedTrackColor = C.accent, checkedThumbColor = C.accentFg, uncheckedTrackColor = C.surface2, uncheckedThumbColor = C.muted, uncheckedBorderColor = C.line))
}

@Composable fun CardBox(m: Modifier = Modifier, pad: Dp = 18.dp, content: @Composable ColumnScope.() -> Unit) = Column(m.clip(R16).background(C.surface).border(1.dp, C.line, R16).padding(pad), content = content)

/** Dialog. Inhalt scrollt, Knöpfe bleiben stehen. */
@Composable fun Sheet(title: String, close: () -> Unit, wide: Dp = 460.dp, buttons: (@Composable RowScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) =
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.imePadding().padding(16.dp).widthIn(max = wide).fillMaxWidth().clip(R16).background(C.surface).border(BorderStroke(1.dp, C.line), R16)) {
            Row(Modifier.padding(start = 22.dp, end = 10.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) { Tx(title, T.head, m = Modifier.weight(1f), lines = 2); IBtn(I.close, "Schließen", color = C.muted, f = close) }
            Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp).padding(top = 6.dp, bottom = if (buttons == null) 22.dp else 8.dp), Arrangement.spacedBy(14.dp), content = content)
            if (buttons != null) Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 16.dp), Arrangement.spacedBy(10.dp, Alignment.End), Alignment.CenterVertically, buttons)
        }
    }
@Composable fun Ask(title: String, text: String, ok: String, bad: Boolean = false, close: () -> Unit, f: () -> Unit) = Sheet(title, close, 420.dp, { Btn("Abbrechen", f = close); Btn(ok, main = !bad, bad = bad) { close(); f() } }) { Tx(text, color = C.muted) }

/** Kleines Fenster direkt unter dem Knopf, der es öffnet */
@Composable fun Drop(open: Boolean, close: () -> Unit, width: Dp = 264.dp, pad: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) =
    DropdownMenu(open, close, containerColor = C.surface, shape = R16, border = BorderStroke(1.dp, C.line), shadowElevation = 6.dp, tonalElevation = 0.dp) { Column(Modifier.width(width).padding(horizontal = 8.dp + pad, vertical = pad), content = content) }

/** Zeile in einem Menü */
@Composable fun Item(i: ImageVector, s: String, note: String = "", bad: Boolean = false, f: () -> Unit) = Row(Modifier.fillMaxWidth().clip(R12).clickable(role = Role.Button, onClick = f).heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Ic(i, if (bad) C.bad else C.muted); Column { Tx(s, T.strong, if (bad) C.bad else C.fg); if (note.isNotEmpty()) Tx(note, T.small, C.muted) }
}
@Composable fun Lbl(s: String) = Tx(s, T.small, C.muted)
@Composable fun Empty(t: String, s: String, act: (@Composable () -> Unit)? = null) = Column(Modifier.fillMaxWidth().padding(vertical = 40.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) { Tx(t, T.head); Tx(s, color = C.muted, m = Modifier.widthIn(max = 420.dp).padding(horizontal = 16.dp)); act?.invoke() }

@Composable fun Dot(c: Color, sel: Boolean, size: Dp = 26.dp, label: String = "Farbe", long: (() -> Unit)? = null, f: () -> Unit) {
    @OptIn(ExperimentalFoundationApi::class)
    Box(Modifier.size(size + 12.dp).clip(CircleShape).combinedClickable(role = Role.Button, onLongClick = long, onClick = f).semantics { contentDescription = label; selected = sel }, Alignment.Center) {
        if (sel) Box(Modifier.size(size + 8.dp).border(2.dp, C.fg, CircleShape)); Box(Modifier.size(size - if (sel) 2.dp else 0.dp).clip(CircleShape).background(c).border(1.dp, C.fg.copy(alpha = .38f), CircleShape))
    }
}
