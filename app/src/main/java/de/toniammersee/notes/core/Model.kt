package de.toniammersee.notes.core

import java.util.UUID

/** Jede Seite ist 1000 Einheiten breit, A4 ist 1414 hoch. Alle Koordinaten liegen in diesem Raum. */
const val PAGE_W = 1000f
const val PAGE_H = 1414f

fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(20)

class Pt(@JvmField val x: Float, @JvmField val y: Float) {
    operator fun plus(o: Pt) = Pt(x + o.x, y + o.y)
    operator fun minus(o: Pt) = Pt(x - o.x, y - o.y)
    operator fun times(k: Float) = Pt(x * k, y * k)
    fun len() = kotlin.math.hypot(x, y)
    override fun toString() = "($x, $y)"
}

data class Box(val l: Float, val t: Float, val r: Float, val b: Float) {
    val w get() = r - l
    val h get() = b - t
    val cx get() = (l + r) / 2
    val cy get() = (t + b) / 2
    fun grow(d: Float) = Box(l - d, t - d, r + d, b + d)
    fun has(x: Float, y: Float) = x in l..r && y in t..b
    fun hits(o: Box) = l <= o.r && r >= o.l && t <= o.b && b >= o.t
    infix fun or(o: Box) = Box(minOf(l, o.l), minOf(t, o.t), maxOf(r, o.r), maxOf(b, o.b))
}

enum class PenKind(val label: String) { FOUNTAIN("Füller"), FINELINER("Fineliner"), HIGHLIGHTER("Marker") }

/**
 * Ein Strich, unveränderlich. [xy] = x0,y0,x1,y1,… [pr] = Druck je Punkt (nur Füller).
 * [width] ist die Grundbreite in Seiteneinheiten, [time] der Beginn (ms), damit Aufnahmen zur Schrift passen.
 */
class Stroke(
    @JvmField val xy: FloatArray, val color: Int, val width: Float, val kind: PenKind = PenKind.FINELINER,
    @JvmField val pr: FloatArray? = null, val dash: Int = 0, val time: Long = 0L,
) {
    val n: Int get() = xy.size / 2
    val pressure: Boolean get() = kind == PenKind.FOUNTAIN && dash == 0 && pr != null && pr.size == n
    /** Umriss der Punkte ohne Strichbreite */
    val box: Box by lazy(LazyThreadSafetyMode.PUBLICATION) {
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
        for (i in 0 until n) { val x = xy[2 * i]; val y = xy[2 * i + 1]; if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y }
        Box(l, t, r, b)
    }
    /** Umriss mit Strichbreite, für das Neuzeichnen */
    val ink: Box get() = box.grow(width * 0.8f + 2f)
    fun with(xy: FloatArray = this.xy, color: Int = this.color, width: Float = this.width, kind: PenKind = this.kind, pr: FloatArray? = this.pr, dash: Int = this.dash) =
        Stroke(xy, color, width, kind, pr, dash, time)
}

enum class TextStyle(val label: String) { NORMAL("Normal"), CURSIVE("Schreibschrift"), HAND("Handschrift") }

data class TextBox(val text: String, val x: Float, val y: Float, val size: Float, val color: Int, val style: TextStyle = TextStyle.NORMAL, val underline: Boolean = false, val bold: Boolean = false)

/** [file] ist der Dateiname im Dateispeicher; [rot] in Grad um die Mitte. */
data class ImageBox(val file: String, val x: Float, val y: Float, val w: Float, val h: Float, val rot: Float = 0f)

enum class Paper(val label: String) {
    BLANK("Blanko"), LINED("Liniert"), LINED_MARGIN("Liniert, Rand"), GRID("Kariert"), GRID_MARGIN("Kariert, Rand"),
    GRID_MM("Millimeter"), DOTS("Punkte"), CORNELL("Cornell"), MUSIC("Noten"),
}

/** Hintergrund aus einer PDF: Datei und Seitennummer. Die PDF bleibt im Original erhalten und wird scharf gerendert. */
data class PdfRef(val file: String, val index: Int)

data class Page(
    val id: String = newId(),
    val strokes: List<Stroke> = emptyList(),
    val texts: List<TextBox> = emptyList(),
    val images: List<ImageBox> = emptyList(),
    val h: Float = PAGE_H,
    val paper: Paper = Paper.GRID,
    val pdf: PdfRef? = null,
    val title: String = "",
    val mark: Boolean = false,
    /** Erkannter Text (Handschrift und PDF) für die Suche; [ocrFor] = Zeitstempel des erkannten Stands */
    val ocr: String = "",
    val ocrFor: Long = 0L,
    val ts: Long = 0L,
) {
    val empty: Boolean get() = strokes.isEmpty() && texts.isEmpty() && images.isEmpty() && pdf == null
}

data class Subject(val id: String = newId(), val name: String, val color: Int, val untis: String = "", val ts: Long = 0L, val del: Boolean = false, val order: Int = 0)

/** Kopf eines Hefts. Die Seiten liegen einzeln, damit nur Geändertes gespeichert und abgeglichen wird. */
data class Book(
    val id: String = newId(), val title: String, val subject: String = "", val paper: Paper = Paper.GRID,
    val pages: List<String> = emptyList(), val fav: Boolean = false, val trash: Long = 0L,
    /** letzte Bearbeitung durch den Nutzer */
    val edited: Long = 0L, val ts: Long = 0L,
)

/** Karteikarte. Vorder- und Rückseite sind Bild und/oder Text. [box] = Leitner-Fach 0–5. */
data class Card(
    val id: String = newId(), val front: String = "", val frontText: String = "", val back: String = "", val backText: String = "",
    val subject: String = "", val box: Int = 0, val due: Long = 0L, val ts: Long = 0L, val del: Boolean = false,
)

val SUBJECT_COLORS: List<Int> = listOf(
    0xFF8DB4FF, 0xFFB7A1F7, 0xFF5EE0D8, 0xFFF58CB8, 0xFFF2C94C, 0xFFFF9A5C, 0xFF6FD6A3, 0xFFFF7A8C, 0xFF8ED0F5, 0xFFC5D86D, 0xFFD9A98A, 0xFF9C99B3,
).map { it.toInt() }
