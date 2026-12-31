package de.toniammersee.notes

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import de.toniammersee.notes.ink.SPen
import de.toniammersee.notes.ui.*
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    val nav = Nav()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        if (b == null) take(intent) else b.getStringArrayList("open")?.let { nav.open.addAll(it.filter { x -> App.it.repo.book(x) != null }) }
        setContent { NotesTheme { Root(nav) } }
    }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putStringArrayList("open", ArrayList(nav.open)) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); take(i) }
    override fun onStart() { super.onStart(); App.it.hub.start() }
    override fun onStop() { super.onStop(); App.it.hub.flush.toList().forEach { it() }; App.it.hub.sync() }

    /** Dateien aus „Teilen“ und „Öffnen mit“ */
    private fun take(i: Intent?) {
        @Suppress("DEPRECATION") val l: List<Uri> = when (i?.action) {
            Intent.ACTION_VIEW -> listOfNotNull(i.data)
            Intent.ACTION_SEND -> listOfNotNull(if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> (if (Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableArrayListExtra(Intent.EXTRA_STREAM)).orEmpty()
            else -> return
        }
        // Nur echte Freigaben annehmen, keine Pfade in den eigenen Speicher
        nav.incoming = l.filter { it.scheme == "content" && it.authority != "$packageName.files" }
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean = SPen.normal(e) { super.dispatchTouchEvent(it) }
}

@Composable fun Root(nav: Nav) {
    val hub = App.it.hub; val dark = C.dark; val act = LocalContext.current as? ComponentActivity
    // Uhrzeit und Akku bleiben auch im hellen Design lesbar
    LaunchedEffect(dark) { act?.window?.let { w -> WindowCompat.getInsetsController(w, w.decorView).run { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark } } }
    Box(Modifier.fillMaxSize().background(C.bg)) {
        BackHandler(nav.open.isEmpty() && (nav.tab != Tab.BOOKS || nav.filter.isNotEmpty() || nav.query.isNotEmpty())) { nav.show("") }
        if (nav.open.isEmpty()) Shell(nav) else key(nav.open.first()) { Editor(nav) }
        Incoming(nav); nav.homework?.let { Homework(it) { nav.homework = null } }
        if (nav.busy.isNotEmpty()) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .55f)).clickable(enabled = true, onClick = {}), Alignment.Center) { Row(Modifier.clip(R16).background(C.surface).padding(22.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(24.dp), C.accent, 3.dp); Tx(nav.busy, T.strong) } }
        if (hub.toast.isNotEmpty()) { LaunchedEffect(hub.toast) { delay(1800L + hub.toast.length * 45); hub.toast = "" }
            Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(20.dp, 76.dp).clip(R12).background(C.fg).clickable { hub.toast = "" }.padding(18.dp, 12.dp).semantics { liveRegion = LiveRegionMode.Polite }) { Tx(hub.toast, T.strong, C.bg) } }
    }
}
