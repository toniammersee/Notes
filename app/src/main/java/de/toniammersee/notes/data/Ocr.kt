package de.toniammersee.notes.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.digitalink.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.Ink
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.android.gms.tasks.Task as GTask
import de.toniammersee.notes.core.*
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

private suspend fun <T> GTask<T>.await(): T? = suspendCancellableCoroutine { c -> addOnCompleteListener { c.resume(if (it.isSuccessful) it.result else null) } }

/** Handschrift- und Texterkennung auf dem Gerät. Das Handschriftmodell wird einmal geladen (etwa 20 MB). */
object Ocr {
    enum class State { OFF, LOADING, READY, FAILED }
    var state by mutableStateOf(State.OFF); private set
    private var rec: DigitalInkRecognizer? = null
    private val text by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    suspend fun prepare(): Boolean {
        if (rec != null) return true
        state = State.LOADING
        val m = runCatching { DigitalInkRecognitionModelIdentifier.fromLanguageTag("de-DE") ?: DigitalInkRecognitionModelIdentifier.fromLanguageTag("de") }.getOrNull()?.let { DigitalInkRecognitionModel.builder(it).build() } ?: run { state = State.FAILED; return false }
        val mgr = RemoteModelManager.getInstance()
        if (mgr.isModelDownloaded(m).await() != true) { mgr.download(m, DownloadConditions.Builder().build()).await(); if (mgr.isModelDownloaded(m).await() != true) { state = State.FAILED; return false } }
        rec = DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(m).build()); state = State.READY; return true
    }

    /** Ordnet Striche zu Zeilen: was sich in der Höhe überlappt, gehört zusammen. */
    fun lines(l: List<Stroke>): List<List<Stroke>> {
        class L(var t: Float, var b: Float, val s: ArrayList<Stroke>)
        val out = ArrayList<L>()
        l.filter { it.kind != PenKind.HIGHLIGHTER && it.n > 1 }.sortedBy { it.box.t }.forEach { s ->
            val h = out.filter { s.box.cy in it.t..it.b }.minByOrNull { kotlin.math.abs((it.t + it.b) / 2 - s.box.cy) }
            // Hohe Zeichnungen dürfen keine Zeilen verschlucken
            if (h == null) out += L(s.box.t, s.box.b, arrayListOf(s)) else { h.s += s; if (maxOf(h.b, s.box.b) - minOf(h.t, s.box.t) < 110f) { h.t = minOf(h.t, s.box.t); h.b = maxOf(h.b, s.box.b) } }
        }
        return out.sortedBy { it.t }.map { x -> x.s.sortedBy { it.box.l } }
    }
    suspend fun ink(l: List<Stroke>): String? {
        val r = rec ?: return null; val out = ArrayList<String>()
        for (line in lines(l)) {
            val b = Ink.builder(); var t = 0L
            line.forEach { s -> val sb = Ink.Stroke.builder(); for (i in 0 until s.n) { sb.addPoint(Ink.Point.create(s.xy[2 * i], s.xy[2 * i + 1], t)); t += 8 }; t += 120; b.addStroke(sb.build()) }
            r.recognize(b.build()).await()?.candidates?.firstOrNull()?.text?.takeIf { it.isNotBlank() }?.let { out += it }
        }
        return out.joinToString("\n")
    }
    suspend fun print(b: android.graphics.Bitmap): String? = text.process(InputImage.fromBitmap(b, 0)).await()?.text

    /** Text einer Seite für die Suche: Handschrift und gedruckter Text aus PDF und Bildern. null = gerade nicht möglich. */
    suspend fun page(p: Page, files: FileStore): String? {
        val out = ArrayList<String>()
        if (p.strokes.isNotEmpty()) out += ink(p.strokes) ?: return null
        p.pdf?.let { r -> files.pdf(r, 1536)?.let { out += print(it) ?: return null } }
        p.images.forEach { i -> files.image(i.file)?.let { out += print(it) ?: return null } }
        return out.filter { it.isNotBlank() }.joinToString("\n")
    }
}
