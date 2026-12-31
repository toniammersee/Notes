package de.toniammersee.notes.data

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.toniammersee.notes.core.*
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

enum class Tool { PEN, MARKER, ERASER, LASSO, SHAPE, TEXT, LASER, HAND }

data class Pen(val kind: PenKind, val color: Int, val width: Float, val dash: Int = 0) {
    override fun toString() = "${kind.name},$color,$width,$dash"
    companion object { fun parse(s: String): Pen? = s.split(",").let { p -> runCatching { Pen(PenKind.valueOf(p[0]), p[1].toInt(), p[2].toFloat(), p.getOrNull(3)?.toInt() ?: 0) }.getOrNull() } }
}

/** Einstellungen; jede Änderung wirkt sofort und wird gespeichert. */
class Prefs(ctx: Context) {
    val sp: SharedPreferences = ctx.getSharedPreferences("notes", Context.MODE_PRIVATE)

    private inner class P<T>(val key: String, init: T, val put: SharedPreferences.Editor.(String, T) -> Unit) : ReadWriteProperty<Any?, T> {
        private var v by mutableStateOf(init)
        override fun getValue(thisRef: Any?, property: KProperty<*>) = v
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) { v = value; sp.edit().apply { put(key, value) }.apply() }
    }
    private fun b(k: String, d: Boolean) = P(k, sp.getBoolean(k, d)) { a, v -> putBoolean(a, v) }
    private fun i(k: String, d: Int) = P(k, sp.getInt(k, d)) { a, v -> putInt(a, v) }
    private fun f(k: String, d: Float) = P(k, sp.getFloat(k, d)) { a, v -> putFloat(a, v) }
    private fun s(k: String, d: String) = P(k, sp.getString(k, d) ?: d) { a, v -> putString(a, v) }

    /** 0 = dunkel, 1 = hell, 2 = wie das Gerät */
    var theme by i("theme", 0)
    var darkPaper by b("darkPaper", false)
    /** Nur der Stift schreibt, der Finger blättert. Schaltet sich beim ersten Stiftkontakt ein. */
    var penOnly by b("penOnly", false)
    var penSeen by b("penSeen", false)
    var holdShape by b("holdShape", true)
    var paper by s("paper", Paper.GRID.name)
    var ocr by b("ocr", false)
    var recordHint by b("recordHint", false)

    // Stiftdaten: Startwerte, Palette und Grenzen aus der alten App
    var tool by s("tool", Tool.PEN.name)
    var penKind by s("penKind", PenKind.FOUNTAIN.name)
    var penColor by i("penColor", PEN_COLORS[0])
    var penWidth by f("penWidth", 3f)
    var penDash by i("penDash", 0)
    var markColor by i("markColor", MARK_COLORS[0])
    var markWidth by f("markWidth", 24f)
    var shape by s("shape", Shape.LINE.name)
    var eraser by f("eraser", 14f)
    /** true = nur den berührten Teil, false = ganzen Strich */
    var eraserFine by b("eraserFine", false)
    var laser by i("laser", 0xFFFF1744.toInt())
    private var favs by s("favs", "")
    private var cols by s("cols", "")
    var pens: List<Pen> get() = favs.split(";").mapNotNull { Pen.parse(it) }; set(v) { favs = v.take(8).joinToString(";") }
    var colors: List<Int> get() = cols.split(",").mapNotNull { it.toIntOrNull() }; set(v) { cols = v.takeLast(12).joinToString(",") }

    /** Die drei Farben in der Werkzeugzeile. Eine neue Farbe ersetzt die gerade gewählte. */
    private var quickPen by s("quickPen", ""); private var quickMark by s("quickMark", "")
    fun quick(): List<Int> { val m = tool == Tool.MARKER.name; val l = (if (m) quickMark else quickPen).split(",").mapNotNull { it.toIntOrNull() }.takeIf { it.size == 3 } ?: (if (m) MARK_COLORS else PEN_COLORS).take(3); val c = if (m) markColor else penColor; return if (c in l) l else l.take(2) + c }
    fun color(c: Int) {
        val m = tool == Tool.MARKER.name; val old = if (m) markColor else penColor; val l = quick(); val n = (if (c in l) l else l.map { if (it == old) c else it }).joinToString(",")
        if (m) { quickMark = n; markColor = c } else { quickPen = n; penColor = c }; if (c !in colors && c !in PEN_COLORS && c !in MARK_COLORS) colors += c
    }

    var planer by s("planer", "")
    var untis by s("untis", "")
    var untisLogin by s("untisLogin", "")
    var auth by s("auth", "")
    var up by s("up", "")

    val pen: Pen get() = if (tool == Tool.MARKER.name) Pen(PenKind.HIGHLIGHTER, markColor, markWidth * MARK_FACTOR) else Pen(enumOr(penKind, PenKind.FOUNTAIN), penColor, penWidth, penDash)
    fun use(p: Pen) { if (p.kind == PenKind.HIGHLIGHTER) { markColor = p.color; markWidth = p.width; tool = Tool.MARKER.name } else { penKind = p.kind.name; penColor = p.color; penWidth = p.width; penDash = p.dash; tool = Tool.PEN.name } }

    companion object {
        const val MARK_FACTOR = 3f
        val PEN_COLORS = listOf(0xFF111111, 0xFF1565C0, 0xFFC62828, 0xFF2E7D32, 0xFFEF6C00).map { it.toInt() }
        val MARK_COLORS = listOf(0xFFFFEB3B, 0xFF8BC34A, 0xFFF48FB1, 0xFF64B5F6, 0xFFFFB74D).map { it.toInt() }
    }
}

/** Verschlüsselt kurze Texte mit einem Schlüssel, der das Gerät nie verlässt. */
object Vault {
    private fun key(create: Boolean): SecretKey? {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey("notes", null) as? SecretKey)?.let { return it }; if (!create) return null
        val spec = KeyGenParameterSpec.Builder("notes", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
    }
    fun seal(s: String): String { val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key(true)) }; return Base64.encodeToString(c.iv + c.doFinal(s.toByteArray()), Base64.NO_WRAP) }
    fun open(s: String): String? = runCatching { val r = Base64.decode(s, Base64.NO_WRAP); val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, r, 0, 12)) }; String(c.doFinal(r, 12, r.size - 12)) }.getOrNull()
}
