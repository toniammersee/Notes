package de.toniammersee.notes.data

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Base64

class CloudError(msg: String, val offline: Boolean = false, val auth: Boolean = false, val conflict: Boolean = false) : Exception(msg)

/** Dokument im Format des Upcurve-Kontos: eine Tabelle [r] und eine Revision. Werte sind String oder ByteArray. */
class Doc(val r: Map<String, Any>, val rev: String, val time: String = "")

sealed class Write(val doc: String) {
    /** Setzt nur die genannten Einträge, null löscht. [ifTime]: nur, wenn das Dokument unverändert ist ("" = darf nicht existieren). */
    class Put(doc: String, val r: Map<String, Any?>, val rev: String, val ifTime: String? = null) : Write(doc)
    class Del(doc: String) : Write(doc)
}

interface Store {
    fun get(doc: String): Doc?
    fun commit(w: List<Write>)
}

/** Einzige Stelle, die über Schreibziele entscheidet: eigene Dokumente und im Planer nur einzelne Aufgaben. */
fun guard(w: List<Write>): List<Write> = w.onEach {
    val own = Regex("c_notes_[A-Za-z0-9_-]{1,56}").matches(it.doc)
    val task = it is Write.Put && it.doc == "c_planer_tasks" && it.r.isNotEmpty() && it.r.values.all { v -> v is Map<*, *> }
    if (!own && !task) throw IllegalStateException("Schreiben außerhalb von Notes verhindert: ${it.doc}")
}

/** Konto von Upcurve über REST (Firebase Auth und Firestore). Aufrufe blockieren, also nur im Hintergrund. */
class Cloud(private val prefs: Prefs, private val host: String = "https://firestore.googleapis.com") : Store {
    private var a: JSONObject? = runCatching { JSONObject(prefs.auth) }.getOrNull()
    val uid: String? get() = a?.optString("uid")?.ifEmpty { null }
    val email: String get() = a?.optString("email").orEmpty()

    private fun http(url: String, method: String, body: String?, type: String = "application/json", token: String? = null): Pair<Int, JSONObject> {
        val c = try { URL(url).openConnection() as HttpURLConnection } catch (e: Exception) { throw CloudError("Keine Internetverbindung.", offline = true) }
        try {
            c.requestMethod = method; c.connectTimeout = 15000; c.readTimeout = 60000
            if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", type); val b = body.toByteArray(); c.setFixedLengthStreamingMode(b.size); c.outputStream.use { it.write(b) } }
            val code = c.responseCode; val t = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            return code to (runCatching { JSONObject(t) }.getOrNull() ?: runCatching { JSONArray(t).getJSONObject(0) }.getOrDefault(JSONObject()))
        } catch (e: java.io.IOException) { throw CloudError("Keine Internetverbindung.", offline = true) } finally { c.disconnect() }
    }
    private fun authError(j: JSONObject): CloudError {
        val m = j.optJSONObject("error")?.optString("message").orEmpty()
        return CloudError(when {
            m.startsWith("EMAIL_NOT_FOUND") || m.startsWith("INVALID_PASSWORD") || m.startsWith("INVALID_LOGIN") -> "E-Mail oder Passwort stimmt nicht."
            m.startsWith("INVALID_EMAIL") -> "Die E-Mail-Adresse ist ungültig."
            m.startsWith("MISSING_PASSWORD") -> "Gib ein Passwort ein."
            m.startsWith("TOO_MANY") -> "Zu viele Versuche. Warte ein paar Minuten."
            m.startsWith("USER_DISABLED") -> "Dieses Konto ist gesperrt."
            else -> m.ifEmpty { "Anmeldung fehlgeschlagen." }
        })
    }
    private fun keep(uid: String, email: String, id: String, refresh: String, sec: Long) { val n = JSONObject().put("uid", uid).put("email", email).put("id", id).put("refresh", refresh).put("exp", System.currentTimeMillis() + (sec - 120) * 1000); a = n; prefs.auth = n.toString() }
    private fun signed(p: Pair<Int, JSONObject>) {
        val (c, j) = p; if (c != 200) throw authError(j)
        if (j.optBoolean("needConfirmation")) throw CloudError("Zu dieser E-Mail gibt es schon ein Konto mit Passwort. Melde dich damit an.")
        keep(j.getString("localId"), j.optString("email"), j.getString("idToken"), j.getString("refreshToken"), j.optLong("expiresIn", 3600))
    }
    fun signIn(email: String, pw: String) = signed(http("$ID/accounts:signInWithPassword?key=$KEY", "POST", JSONObject().put("email", email).put("password", pw).put("returnSecureToken", true).toString()))
    fun signInGoogle(token: String) = signed(http("$ID/accounts:signInWithIdp?key=$KEY", "POST", JSONObject().put("postBody", "id_token=" + URLEncoder.encode(token, "UTF-8") + "&providerId=google.com").put("requestUri", "http://localhost").put("returnSecureToken", true).toString()))
    fun signOut() { a = null; prefs.auth = "" }

    @Synchronized private fun token(): String {
        val x = a ?: throw CloudError("Nicht angemeldet.", auth = true)
        if (System.currentTimeMillis() < x.optLong("exp")) return x.getString("id")
        val (c, j) = http("https://securetoken.googleapis.com/v1/token?key=$KEY", "POST", "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(x.getString("refresh"), "UTF-8"), "application/x-www-form-urlencoded")
        if (c != 200) throw CloudError(if (c < 500) "Anmeldung abgelaufen. Melde dich neu an." else "Der Server antwortet nicht.", auth = c < 500)
        keep(x.getString("uid"), x.optString("email"), j.getString("id_token"), j.optString("refresh_token", x.getString("refresh")), j.optLong("expires_in", 3600)); return j.getString("id_token")
    }
    private fun call(path: String, body: JSONObject? = null): JSONObject? {
        val (c, j) = http("$host/v1/$ROOT$path", if (body == null) "GET" else "POST", body?.toString(), token = token())
        if (c == 200) return j
        if (c == 404 && body == null) return null
        val e = j.optJSONObject("error"); val st = e?.optString("status").orEmpty()
        throw when {
            c == 401 -> { a?.put("exp", 0); CloudError("Anmeldung abgelaufen. Melde dich neu an.", auth = true) }
            st == "FAILED_PRECONDITION" || st == "ABORTED" || st == "ALREADY_EXISTS" || c == 409 -> CloudError("Auf einem anderen Gerät geändert.", conflict = true)
            st == "RESOURCE_EXHAUSTED" -> CloudError("Das Tageslimit des Kontos ist erreicht. Morgen geht der Abgleich weiter.")
            c == 403 -> CloudError("Das Konto erlaubt den Zugriff nicht.")
            else -> CloudError("Konto: " + (e?.optString("message")?.take(140) ?: c.toString()))
        }
    }
    override fun get(doc: String): Doc? {
        val j = call("/users/$uid/gt/$doc") ?: return null; val f = j.optJSONObject("fields") ?: return Doc(emptyMap(), "", j.optString("updateTime"))
        val m = f.optJSONObject("r")?.optJSONObject("mapValue")?.optJSONObject("fields"); val r = HashMap<String, Any>()
        m?.keys()?.forEach { k -> val v = m.getJSONObject(k); val mv = v.optJSONObject("mapValue")?.optJSONObject("fields")
            when { v.has("stringValue") -> r[k] = v.getString("stringValue"); v.has("bytesValue") -> r[k] = Base64.getDecoder().decode(v.getString("bytesValue")); mv != null -> mv.optJSONObject("v")?.optString("stringValue")?.let { r[k] = it } } }
        return Doc(r, f.optJSONObject("rev")?.optString("stringValue").orEmpty(), j.optString("updateTime"))
    }
    /** Zuordnung Teil -> Revision aus dem Kopfdokument von Upcurve */
    fun head(): Map<String, String> { val c = call("/users/$uid/gt/head")?.optJSONObject("fields")?.optJSONObject("chunks")?.optJSONObject("mapValue")?.optJSONObject("fields") ?: return emptyMap(); return c.keys().asSequence().associateWith { c.getJSONObject(it).optString("stringValue") } }
    fun pub(): Map<String, Int> { val f = call("/pub/$uid")?.optJSONObject("fields") ?: return emptyMap(); return listOf("lv", "st").associateWith { f.optJSONObject(it)?.optString("integerValue")?.toIntOrNull() ?: 0 } }

    override fun commit(w: List<Write>) {
        guard(w); val u = uid ?: throw CloudError("Nicht angemeldet.", auth = true)
        fun name(d: String) = "$ROOT/users/$u/gt/$d"
        fun value(v: Any): JSONObject = when (v) {
            is ByteArray -> JSONObject().put("bytesValue", Base64.getEncoder().encodeToString(v)); is Boolean -> JSONObject().put("booleanValue", v)
            is Map<*, *> -> JSONObject().put("mapValue", JSONObject().put("fields", JSONObject().apply { v.forEach { (k, x) -> put(k as String, value(x!!)) } })); else -> JSONObject().put("stringValue", v.toString())
        }
        val l = JSONArray()
        w.forEach { x -> when (x) {
            is Write.Del -> l.put(JSONObject().put("delete", name(x.doc)))
            is Write.Put -> {
                val r = JSONObject(); x.r.forEach { (k, v) -> if (v != null) r.put(k, value(v)) }
                val o = JSONObject().put("update", JSONObject().put("name", name(x.doc)).put("fields", JSONObject().put("r", JSONObject().put("mapValue", JSONObject().put("fields", r))).put("rev", JSONObject().put("stringValue", x.rev))))
                    .put("updateMask", JSONObject().put("fieldPaths", JSONArray(x.r.keys.map { "r.`$it`" } + "rev")))
                if (x.ifTime == "") o.put("currentDocument", JSONObject().put("exists", false)) else if (x.ifTime != null) o.put("currentDocument", JSONObject().put("updateTime", x.ifTime))
                l.put(o)
            }
        } }
        call(":commit", JSONObject().put("writes", l))
    }

    companion object {
        private const val PROJECT = "gymapp-55e4e"
        // Öffentliche Kennungen der Upcurve-Web-App, kein Geheimnis: den Zugriff regeln Anmeldung und Firestore-Regeln
        private const val KEY = "AIzaSyCUTzkA9ldrds7MQFBAEkSdcSMXPhzMj6c"
        const val GOOGLE_CLIENT = "45977942325-4uaml2rrbrj3ufnh10n1j3q3i0u8atv2.apps.googleusercontent.com"
        private const val ID = "https://identitytoolkit.googleapis.com/v1"
        private const val ROOT = "projects/$PROJECT/databases/(default)/documents"
    }
}
