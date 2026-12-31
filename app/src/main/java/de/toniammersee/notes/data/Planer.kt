package de.toniammersee.notes.data

import de.toniammersee.notes.core.*
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

data class Exam(val id: String, val title: String, val day: LocalDate, val due: Boolean, val note: String)
data class Task(val id: String, val title: String, val due: LocalDate?, val done: Boolean, val raw: JSONObject)

/**
 * Verbindung zum Planer und zu Upcurve über dasselbe Konto. Liest Prüfungen und Aufgaben.
 * Geschrieben werden nur einzelne Aufgaben im Planer (neue Hausaufgabe, abgehakt), im Format des Planers.
 */
object Planer {
    private fun day(s: String?) = runCatching { LocalDate.parse(s) }.getOrNull()

    fun exams(events: Map<String, Any>, today: LocalDate): List<Exam> = events.values.mapNotNull { runCatching { JSONObject(it as String) }.getOrNull() }
        .filter { !it.optBoolean("del") && it.optString("kind") in listOf("exam", "due") && it.optString("area") == "schule" }
        .mapNotNull { o -> day(o.optString("day"))?.let { Exam(o.getString("id"), o.optString("title"), it, o.optString("kind") == "due", o.optString("note")) } }
        .filter { !it.day.isBefore(today) }.sortedBy { it.day }

    fun tasks(r: Map<String, Any>, now: Long = System.currentTimeMillis()): List<Task> = r.values.mapNotNull { runCatching { JSONObject(it as String) }.getOrNull() }
        .filter { !it.optBoolean("del") && it.optString("area") == "schule" && it.optString("title").isNotBlank() && (!it.optBoolean("done") || now - it.optLong("doneAt") < 864e5) }
        .map { Task(it.getString("id"), it.optString("title"), day(it.optString("due")), it.optBoolean("done"), it) }.sortedWith(compareBy({ it.done }, { it.due ?: LocalDate.MAX }))

    fun newTask(title: String, due: LocalDate?, note: String = "", now: Long = System.currentTimeMillis()) = Task(now.toString(36) + newId().take(7), title.trim().take(200), due, false,
        JSONObject()).let { t -> t.copy(raw = JSONObject().put("id", t.id).put("ts", now).put("title", t.title).put("area", "schule").put("due", due?.toString() ?: "").put("prio", 0).put("note", note.take(4000)).put("done", false).put("doneAt", 0)) }
    fun toggled(t: Task, now: Long = System.currentTimeMillis()): Task { val d = !t.done; return t.copy(done = d, raw = JSONObject(t.raw.toString()).put("done", d).put("doneAt", if (d) now else 0).put("ts", maxOf(now, t.raw.optLong("ts") + 1))) }

    /** Prüfsumme wie im Planer (FNV-1a über UTF-16, Basis 36) */
    fun hash(s: String): String { var h = 2166136261u; for (c in s) { h = h xor c.code.toUInt(); h *= 16777619u }; return h.toString(36) }
    fun write(t: Task): Write { val v = t.raw.toString(); return Write.Put("c_planer_tasks", mapOf(t.id to mapOf("v" to v, "h" to hash(v), "d" to false)), System.currentTimeMillis().toString(36) + newId().take(4)) }
}

/** Zuletzt geladener Stand, damit alles auch offline zu sehen ist. */
data class Linked(val exams: List<Exam> = emptyList(), val tasks: List<Task> = emptyList()) {
    fun json(): String = JSONObject().put("e", JSONArray(exams.map { JSONObject().put("id", it.id).put("t", it.title).put("d", it.day.toString()).put("u", it.due).put("n", it.note) })).put("t", JSONArray(tasks.map { it.raw })).toString()
    companion object {
        fun parse(s: String, today: LocalDate = LocalDate.now()): Linked = runCatching { val o = JSONObject(s)
            Linked(o.getJSONArray("e").objs().map { Exam(it.getString("id"), it.optString("t"), LocalDate.parse(it.getString("d")), it.optBoolean("u"), it.optString("n")) }.filter { !it.day.isBefore(today) },
                Planer.tasks(o.getJSONArray("t").objs().associate { it.getString("id") to it.toString() })) }.getOrDefault(Linked())
    }
}
