package de.toniammersee.notes.data

import de.toniammersee.notes.core.objs
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.time.LocalDate
import java.time.LocalDateTime
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class Lesson(val day: LocalDate, val from: Int, val to: Int, val title: String, val short: String, val room: String, val off: Boolean, val changed: Boolean, val exam: Boolean, val note: String)

/**
 * Stundenplan aus WebUntis, gleiche Schnittstelle wie im Planer (Untis-Handy-App). Liest nur.
 * Sie ist nicht öffentlich beschrieben und kann sich ändern.
 */
object Untis {
    class Login(val host: String, val school: String, val user: String, val key: String) { fun json() = JSONObject().put("host", host).put("school", school).put("user", user).put("key", key).toString() }

    fun fromQr(text: String): Login? {
        val q = Regex("^\\s*untis://setschool/?\\?(.+)$", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)?.trim() ?: return null
        val m = q.split("&").associate { it.substringBefore('=') to runCatching { URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") }.getOrDefault("") }
        return login(m["url"].orEmpty(), m["school"].orEmpty(), m["user"].orEmpty(), m["key"].orEmpty())
    }
    fun login(host: String, school: String, user: String, key: String): Login? {
        val h = host.trim().replace(Regex("^https?://", RegexOption.IGNORE_CASE), "").substringBefore('/').lowercase(); val k = key.replace(Regex("[\\s-]"), "").trimEnd('=').uppercase()
        return if (Regex("[a-z0-9-]+(\\.[a-z0-9-]+)+").matches(h) && school.isNotBlank() && user.isNotBlank() && Regex("[A-Z2-7]{8,}").matches(k)) Login(h, school.trim(), user.trim(), k) else null
    }
    fun parse(json: String): Login? = runCatching { JSONObject(json).let { Login(it.getString("host"), it.getString("school"), it.getString("user"), it.getString("key")) } }.getOrNull()

    /** Einmalcode nach RFC 6238 */
    fun totp(key: String, time: Long): Int {
        val out = java.io.ByteArrayOutputStream(); var bits = 0; var n = 0
        for (c in key) { n = (n shl 5) or "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".indexOf(c); bits += 5; if (bits >= 8) { bits -= 8; out.write((n shr bits) and 255); n = n and ((1 shl bits) - 1) } }
        val h = Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(out.toByteArray(), "HmacSHA1")) }.doFinal(ByteBuffer.allocate(8).putLong(time / 30000).array())
        return (ByteBuffer.wrap(h, h[19].toInt() and 15, 4).int and 0x7fffffff) % 1_000_000
    }

    private fun call(l: Login, method: String, p: JSONObject): JSONObject {
        val now = System.currentTimeMillis()
        val body = JSONObject().put("id", "notes").put("jsonrpc", "2.0").put("method", method).put("params", JSONArray().put(p.put("auth", JSONObject().put("user", l.user).put("otp", totp(l.key, now)).put("clientTime", now)))).toString()
        val t: String; val code: Int
        try {
            val c = URL("https://${l.host}/WebUntis/jsonrpc_intern.do?m=$method&school=${URLEncoder.encode(l.school, "UTF-8")}&v=i2.2").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.connectTimeout = 15000; c.readTimeout = 25000; c.doOutput = true; c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray()) }; code = c.responseCode; t = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        } catch (e: java.io.IOException) { throw CloudError("Keine Verbindung zu Untis.", offline = true) }
        val o = runCatching { JSONObject(t) }.getOrNull() ?: throw CloudError(if (code >= 500) "Untis ist gerade nicht erreichbar." else "Untis antwortet unerwartet ($code).", offline = code >= 500)
        o.optJSONObject("error")?.let { e -> val c = e.optInt("code"); throw CloudError(when (c) { -8500 -> "Untis kennt diese Schule nicht."; -8502 -> "Untis kennt diesen Benutzer nicht."; -8504 -> "Untis lehnt den Zugang ab. Verbinde neu mit einem frischen QR-Code."; -8524 -> "Die Uhrzeit deines Geräts weicht ab. Stelle sie in Android auf automatisch."; else -> "Untis meldet einen Fehler: ${e.optString("message").take(80)} ($c)" }, auth = c in listOf(-8500, -8502, -8504)) }
        return o.optJSONObject("result") ?: throw CloudError("Untis antwortet unerwartet ($code).")
    }

    /** Diese und die nächste Woche */
    fun load(l: Login, today: LocalDate = LocalDate.now()): List<Lesson> {
        val u = call(l, "getUserData2017", JSONObject()); val ud = u.optJSONObject("userData") ?: JSONObject(); val kid = ud.optJSONArray("children")?.optJSONObject(0)
        val id = ud.optInt("elemId").takeIf { it != 0 } ?: kid?.optInt("id") ?: throw CloudError("Zu diesem Zugang gehört kein eigener Stundenplan.")
        val type = if (ud.optInt("elemId") != 0) ud.optString("elemType") else "STUDENT"; val md = u.optJSONObject("masterData") ?: JSONObject()
        val mon = today.minusDays((today.dayOfWeek.value - 1).toLong())
        return (0L..1L).flatMap { w ->
            val r = call(l, "getTimetable2017", JSONObject().put("id", id).put("type", type).put("startDate", mon.plusWeeks(w).toString()).put("endDate", mon.plusWeeks(w).plusDays(6).toString()).put("masterDataTimestamp", md.optLong("timeStamp")).put("timetableTimestamp", 0).put("timetableTimestamps", JSONArray()))
            lessons(r, md)
        }
    }

    fun lessons(r: JSONObject, md: JSONObject): List<Lesson> {
        val ix = HashMap<String, JSONObject>()
        listOf(md, r.optJSONObject("masterData") ?: JSONObject()).forEach { m -> listOf("SUBJECT" to "subjects", "ROOM" to "rooms", "TEACHER" to "teachers").forEach { (t, k) -> m.optJSONArray(k)?.objs()?.forEach { ix[t + it.optInt("id")] = it } } }
        val l = r.optJSONObject("timetable")?.optJSONArray("periods")?.objs().orEmpty().mapNotNull { p ->
            val a = runCatching { LocalDateTime.parse(p.optString("startDateTime").take(16)) }.getOrNull() ?: return@mapNotNull null; val b = runCatching { LocalDateTime.parse(p.optString("endDateTime").take(16)) }.getOrNull() ?: return@mapNotNull null
            val el = p.optJSONArray("elements")?.objs().orEmpty(); val s = p.optJSONArray("is")?.let { x -> (0 until x.length()).map { x.optString(it) } }.orEmpty(); val tx = p.optJSONObject("text")
            fun names(t: String, f: (JSONObject) -> Int = { it.optInt("id") }) = el.filter { it.optString("type") == t }.mapNotNull { ix[t + f(it)]?.optString("name") }.filter { it.isNotEmpty() }.distinct().joinToString(", ")
            fun old(t: String) = el.filter { it.optString("type") == t && it.optInt("orgId") != 0 && it.optInt("orgId") != it.optInt("id") }.mapNotNull { ix[t + it.optInt("orgId")]?.optString("name") }.joinToString(", ")
            val sub = el.filter { it.optString("type") == "SUBJECT" }.firstNotNullOfOrNull { ix["SUBJECT" + it.optInt("id")] }; val oR = old("ROOM"); val oT = old("TEACHER"); val oS = old("SUBJECT")
            val note = listOfNotNull(oS.ifEmpty { null }?.let { "Statt $it" }, oR.ifEmpty { null }?.let { "Raum geändert, sonst $it" }, oT.ifEmpty { null }?.let { "Vertretung für $it" }, tx?.optString("substitution")?.ifBlank { null }, tx?.optString("info")?.ifBlank { null }).joinToString(". ")
            val off = "CANCELLED" in s
            Lesson(a.toLocalDate(), a.hour * 60 + a.minute, b.hour * 60 + b.minute, sub?.optString("longName")?.ifBlank { null } ?: sub?.optString("name")?.ifBlank { null } ?: tx?.optString("lesson")?.ifBlank { null } ?: "Unterricht", sub?.optString("name").orEmpty(), names("ROOM"), off, !off && ("IRREGULAR" in s || oR.isNotEmpty() || oT.isNotEmpty() || oS.isNotEmpty()), "EXAM" in s || p.optJSONObject("exam") != null, note)
        }
        // Doppelstunden zusammenfassen
        val out = ArrayList<Lesson>()
        l.sortedWith(compareBy({ it.day }, { it.from })).forEach { x -> val i = out.indexOfLast { it.day == x.day && x.from >= it.to && x.from - it.to <= 5 && it.copy(from = 0, to = 0) == x.copy(from = 0, to = 0) }; if (i >= 0) out[i] = out[i].copy(to = x.to) else out += x }
        return out
    }
    fun json(l: List<Lesson>) = JSONArray(l.map { JSONObject().put("d", it.day.toString()).put("a", it.from).put("b", it.to).put("t", it.title).put("s", it.short).put("r", it.room).put("o", it.off).put("c", it.changed).put("e", it.exam).put("n", it.note) })
    fun from(a: JSONArray?) = a?.objs().orEmpty().mapNotNull { runCatching { Lesson(LocalDate.parse(it.getString("d")), it.getInt("a"), it.getInt("b"), it.optString("t"), it.optString("s"), it.optString("r"), it.optBoolean("o"), it.optBoolean("c"), it.optBoolean("e"), it.optString("n")) }.getOrNull() }
}
fun hm(m: Int) = "%02d:%02d".format(m / 60, m % 60)
