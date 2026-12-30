package de.toniammersee.notes.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.roundToInt

fun JSONArray.objs(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
fun JSONArray.strs(): List<String> = (0 until length()).map { optString(it) }
inline fun <reified T : Enum<T>> enumOr(s: String?, d: T): T = enumValues<T>().firstOrNull { it.name == s } ?: d

/**
 * Seitenformat: Kennung, Zeitstempel, dann gzip aus JSON-Kopf (Texte, Bilder, Titel …) und Strichen als Differenzen
 * in 1/16-Einheiten. Eine volle Seite braucht so grob 100–200 KB statt über 1 MB als JSON.
 */
object Codec {
    private const val MAGIC = 0x4E505031 // "NPP1"
    private const val Q = 16f

    fun encode(p: Page): ByteArray {
        val bos = ByteArrayOutputStream()
        DataOutputStream(bos).apply { writeInt(MAGIC); writeLong(p.ts) }
        DataOutputStream(GZIPOutputStream(bos).buffered()).use { o ->
            val head = head(p).toString().toByteArray(); o.writeInt(head.size); o.write(head)
            o.writeInt(p.strokes.size)
            p.strokes.forEach { s ->
                o.writeInt(s.color); o.writeFloat(s.width); o.writeByte(s.kind.ordinal); o.writeByte(s.dash); o.writeLong(s.time); o.writeInt(s.n)
                var lx = 0; var ly = 0
                for (i in 0 until s.n) { val x = (s.xy[2 * i] * Q).roundToInt(); val y = (s.xy[2 * i + 1] * Q).roundToInt(); varint(o, x - lx); varint(o, y - ly); lx = x; ly = y }
                val pr = s.pr?.takeIf { it.size == s.n }; o.writeBoolean(pr != null)
                if (pr != null) { var l = 0; pr.forEach { val v = (it.coerceIn(0f, 1f) * 255).roundToInt(); o.writeByte(v - l); l = v } }
            }
        }
        return bos.toByteArray()
    }

    /** Zeitstempel aus den ersten 12 Bytes, ohne die Seite auszupacken */
    fun stamp(b: ByteArray): Long = DataInputStream(ByteArrayInputStream(b)).let { require(it.readInt() == MAGIC) { "Unbekanntes Seitenformat" }; it.readLong() }

    fun decode(b: ByteArray): Page = stamp(b).let { DataInputStream(GZIPInputStream(ByteArrayInputStream(b, 12, b.size - 12)).buffered()) }.use { d ->
        val hb = ByteArray(d.readInt().also { require(it in 0..50_000_000) }); d.readFully(hb)
        val n = d.readInt(); require(n in 0..5_000_000)
        val st = ArrayList<Stroke>(minOf(n, 10_000))
        repeat(n) {
            val c = d.readInt(); val w = d.readFloat(); val k = PenKind.entries.getOrElse(d.readByte().toInt()) { PenKind.FINELINER }; val dash = d.readByte().toInt(); val t = d.readLong()
            val m = d.readInt(); require(m in 0..5_000_000)
            val xy = FloatArray(m * 2); var x = 0; var y = 0
            for (i in 0 until m) { x += varint(d); y += varint(d); xy[2 * i] = x / Q; xy[2 * i + 1] = y / Q }
            val pr = if (d.readBoolean()) { var l = 0; FloatArray(m) { l = (l + d.readByte()) and 255; l / 255f } } else null
            if (m > 0) st += Stroke(xy, c, w, k, pr, dash, t)
        }
        unhead(JSONObject(String(hb)), st)
    }

    private fun varint(o: DataOutputStream, v: Int) { var z = (v shl 1) xor (v shr 31); while (z and 0x7F.inv() != 0) { o.writeByte((z and 0x7F) or 0x80); z = z ushr 7 }; o.writeByte(z) }
    private fun varint(d: DataInputStream): Int { var r = 0; var s = 0; while (true) { val b = d.readUnsignedByte(); r = r or ((b and 0x7F) shl s); if (b and 0x80 == 0) break; s += 7; require(s < 35) }; return (r ushr 1) xor -(r and 1) }

    private fun head(p: Page) = JSONObject().put("id", p.id).put("h", p.h.toDouble()).put("paper", p.paper.name).put("title", p.title).put("mark", p.mark).put("ocr", p.ocr).put("ocrFor", p.ocrFor).put("ts", p.ts)
        .put("texts", JSONArray().apply { p.texts.forEach { t -> put(JSONObject().put("t", t.text).put("x", t.x.toDouble()).put("y", t.y.toDouble()).put("s", t.size.toDouble()).put("c", t.color).put("f", t.style.name).put("u", t.underline).put("b", t.bold)) } })
        .put("images", JSONArray().apply { p.images.forEach { i -> put(JSONObject().put("f", i.file).put("x", i.x.toDouble()).put("y", i.y.toDouble()).put("w", i.w.toDouble()).put("h", i.h.toDouble()).put("r", i.rot.toDouble())) } })
        .apply { p.pdf?.let { put("pdf", it.file).put("pdfi", it.index) } }

    private fun JSONObject.f(k: String, d: Float = 0f) = optDouble(k, d.toDouble()).toFloat()
    fun texts(a: JSONArray?) = a?.objs().orEmpty().map { TextBox(it.optString("t"), it.f("x"), it.f("y"), it.f("s", 28f), it.optInt("c"), enumOr(it.optString("f"), TextStyle.NORMAL), it.optBoolean("u"), it.optBoolean("b")) }
    fun images(a: JSONArray?) = a?.objs().orEmpty().map { ImageBox(it.optString("f"), it.f("x"), it.f("y"), it.f("w"), it.f("h"), it.f("r")) }
    private fun unhead(o: JSONObject, st: List<Stroke>) = Page(
        o.getString("id"), st, texts(o.optJSONArray("texts")), images(o.optJSONArray("images")), o.f("h", PAGE_H), enumOr(o.optString("paper"), Paper.BLANK),
        if (o.has("pdf")) PdfRef(o.getString("pdf"), o.optInt("pdfi")) else null, o.optString("title"), o.optBoolean("mark"), o.optString("ocr"), o.optLong("ocrFor"), o.optLong("ts"),
    )
}

/* Einträge als JSON: für Dateien und für den Abgleich dasselbe Format */
fun Book.json() = JSONObject().put("id", id).put("title", title).put("subject", subject).put("paper", paper.name).put("pages", JSONArray(pages)).put("fav", fav).put("trash", trash).put("edited", edited).put("ts", ts)
fun book(o: JSONObject) = Book(o.getString("id"), o.optString("title"), o.optString("subject"), enumOr(o.optString("paper"), Paper.GRID), o.optJSONArray("pages")?.strs().orEmpty(), o.optBoolean("fav"), o.optLong("trash"), o.optLong("edited"), o.optLong("ts"))
fun Subject.json() = JSONObject().put("id", id).put("name", name).put("color", color).put("untis", untis).put("ts", ts).put("del", del).put("order", order)
fun subject(o: JSONObject) = Subject(o.getString("id"), o.optString("name"), o.optInt("color"), o.optString("untis"), o.optLong("ts"), o.optBoolean("del"), o.optInt("order"))
fun Card.json() = JSONObject().put("id", id).put("front", front).put("ft", frontText).put("back", back).put("bt", backText).put("subject", subject).put("box", box).put("due", due).put("ts", ts).put("del", del)
fun card(o: JSONObject) = Card(o.getString("id"), o.optString("front"), o.optString("ft"), o.optString("back"), o.optString("bt"), o.optString("subject"), o.optInt("box"), o.optLong("due"), o.optLong("ts"), o.optBoolean("del"))
