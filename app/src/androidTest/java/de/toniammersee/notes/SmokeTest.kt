package de.toniammersee.notes

import android.graphics.Bitmap
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import de.toniammersee.notes.core.*
import de.toniammersee.notes.ink.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Läuft auf einem echten Android: Dinge, die sich am Rechner nicht nachstellen lassen. */
@RunWith(AndroidJUnit4::class)
class SmokeTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun find(x: View): InkView? = if (x is InkView) x else (x as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }

    @Test fun schreibenUndPdf() {
        val repo = App.it.repo; val inst = InstrumentationRegistry.getInstrumentation()
        val pdf = PdfDocument().run { val p = startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create()); p.canvas.drawRect(100f, 100f, 300f, 300f, android.graphics.Paint().apply { color = 0xFFFF0000.toInt() }); finishPage(p); java.io.ByteArrayOutputStream().also { writeTo(it) }.toByteArray() }
        val f = repo.files.put(pdf, "pdf"); val b = repo.newBook("Probe", "", Paper.GRID, listOf(Page(pdf = PdfRef(f, 0), h = 1415f)))
        rule.runOnUiThread { rule.activity.nav.openBook(b.id) }; rule.waitForIdle(); Thread.sleep(1500)
        val v = find(rule.activity.window.decorView)!!; val t0 = SystemClock.uptimeMillis(); val pp = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
        for (i in 0..40) { val a = when (i) { 0 -> MotionEvent.ACTION_DOWN; 40 -> MotionEvent.ACTION_UP; else -> MotionEvent.ACTION_MOVE }; val e = MotionEvent.obtain(t0, t0 + i * 8, a, 1, pp, arrayOf(MotionEvent.PointerCoords().apply { x = v.width * (.3f + i * .01f); y = v.height * .5f; pressure = .5f; size = 1f }), 0, 0, 1f, 1f, 1, 0, InputDevice.SOURCE_STYLUS, 0); rule.runOnUiThread { v.dispatchTouchEvent(e) } }
        rule.waitForIdle(); assertEquals(1, v.st.pages[0].strokes.size)
        // Das PDF ist wirklich sichtbar (rotes Quadrat), und der Export lässt sich wieder öffnen
        val bmp = PageRenderer(repo.files).bitmap(v.st.pages[0], false, 1000); assertEquals(0xFFFF0000.toInt(), bmp.getPixel(330, 330))
        val out = File(rule.activity.cacheDir, "x.pdf"); out.outputStream().use { de.toniammersee.notes.data.PdfExport.write(repo, v.st.pages, it) }
        PdfRenderer(ParcelFileDescriptor.open(out, ParcelFileDescriptor.MODE_READ_ONLY)).use { assertEquals(1, it.pageCount) }
        inst.uiAutomation.takeScreenshot()?.let { s -> File(rule.activity.getExternalFilesDir(null), "heft.png").outputStream().use { o -> s.compress(Bitmap.CompressFormat.PNG, 100, o) } }
        rule.onNodeWithContentDescription("Zurück").performClick(); rule.waitForIdle(); assertEquals(1, repo.page(b.pages[0])!!.strokes.size)
    }
}
