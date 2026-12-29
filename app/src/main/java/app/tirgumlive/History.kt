package app.tirgumlive

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The call history: one JSON file per call or microphone session, in the app's own files. No phone number is
 * written anywhere: the other side's name is looked up in the phone's call log when the screen shows it.
 */
class History(private val dir: File) {
    /** One card as the history keeps it. `side`: "other" (the other side of a call), "me", or "mic". */
    data class Line(val id: Int, val side: String, val at: Double, val he: String, val ru: String, val final: Boolean,
                    /** "he", or "ru" / "en": Russian or English speech; `orig` is what was heard then. */
                    val lang: String = "he", val orig: String = "",
                    /** The second translation after the call (0.19.1, the «second» model, MiLMMT-4B): empty until it is done. */
                    val ru2: String = "",
                    /** «? не точно»: the recognizer was unsure of the whole phrase ([app.tirgumlive.live.Doubt.phrase]). */
                    val doubt: Boolean = false,
                    /** How it came to be ([PhoneEngine.note]): only in a trial build. */
                    val note: String = "") {
        /** What was said, in its own language: the transcript's line. */
        val original: String get() = if (lang == "he") he.ifBlank { orig } else orig.ifBlank { if (lang == "ru") ru else "" }
        /** Shown as «не иврит»: another language, which one is not known. */
        val notHebrew: Boolean get() = lang == "he" && ru == app.tirgumlive.live.NotHebrew.TEXT
    }
    /** A button pressed in a call («Ты нажал 5: …»), at seconds from the start. */
    data class Press(val digit: Char, val label: String, val at: Double) {
        /** What the screen and the text show: the digit of a menu's button; a key with no such words may be a digit of a code. */
        val shown: Char get() = if (label.isEmpty()) HIDDEN else digit
        companion object { const val HIDDEN = '•' }
    }

    class Session(
        val id: String,
        val kind: String,          // "call" or "mic"
        val startMs: Long,
        var endMs: Long = startMs,
        val lines: MutableList<Line> = mutableListOf(),
        val presses: MutableList<Press> = mutableListOf(),
        /** My side was recognized and translated after the call. */
        var meDone: Boolean = false,
        /** The other side's gender (0.20.0): "m", "f" as the owner set it or the Hebrew showed it; "" not known. */
        var otherGender: String = "",
        /** The language of the talk: "auto" (Hebrew, with Russian and English found), or "he", "ru", "en" as the owner set it. */
        var lang: String = "auto",
        /** Where the transcript came from: "live" (during the call), "recording" (the whole recording, after it). */
        var transcript: String = "live",
        /** The language of the lines' translation (`Line.ru`): "ru", "en", "he"; "" when not translated. */
        var target: String = "ru",
        /** The translator's speed in this session (0.19.0), null for older calls or when nothing was translated. */
        var speed: Speed? = null,
        /** The model of the lines' `ru2` (0.19.1), "" before a second translation began. */
        var second: String = "",
        /** Every Hebrew line has its `ru2` from [second]. */
        var secondDone: Boolean = false,
        /** The second translation's speed and seconds, when it was done in one go. */
        var secondSpeed: Speed? = null,
        var secondSeconds: Double = 0.0,
        /** «💾 Сохранить» after the call: marked as kept. */
        var kept: Boolean = false,
        /** The text is in a file only because the talk was recorded, not because the user keeps talks: it goes with the sound. */
        var forSound: Boolean = false,
        /** What listened ([PhoneEngine.about]): only in a trial build. */
        var about: String = "",
    ) {
        val seconds: Long get() = maxOf(0L, (endMs - startMs) / 1000)
        /** The first translated sentence of the other side: the list's second line. «не иврит» only when nothing was translated. */
        val summary: String get() = lines.firstOrNull { it.side != "me" && it.ru.isNotBlank() && !it.notHebrew }?.ru
            ?: lines.firstOrNull { it.side != "me" && it.ru.isNotBlank() }?.ru
            ?: lines.firstOrNull { it.side != "me" && it.original.isNotBlank() }?.original ?: ""

        fun toJson(): JSONObject = JSONObject().apply {
            put("id", id)
            put("kind", kind)
            put("start_ms", startMs)
            put("end_ms", endMs)
            put("me_done", meDone)
            put("lang", lang)
            if (kept) put("kept", true)
            if (forSound) put("for_sound", true)
            if (about.isNotEmpty()) put("about", about)
            if (otherGender.isNotEmpty()) put("other_gender", otherGender)
            put("transcript", transcript)
            put("target", target)
            speed?.let { put("speed", it.toJson()) }
            if (second.isNotEmpty()) { put("second", second); put("second_done", secondDone); put("second_seconds", secondSeconds) }
            secondSpeed?.let { put("second_speed", it.toJson()) }
            put("lines", JSONArray().apply {
                for (l in lines) put(JSONObject().apply {
                    put("id", l.id); put("side", l.side); put("at", l.at); put("he", l.he); put("ru", l.ru); put("final", l.final)
                    if (l.lang != "he") put("lang", l.lang)
                    if (l.orig.isNotEmpty()) put("orig", l.orig)
                    if (l.ru2.isNotEmpty()) put("ru2", l.ru2)
                    if (l.doubt) put("doubt", true)
                    if (l.note.isNotEmpty()) put("note", l.note)
                })
            })
            put("presses", JSONArray().apply {
                for (p in presses) put(JSONObject().apply { put("digit", p.digit.toString()); put("label", p.label); put("at", p.at) })
            })
        }

        companion object {
            fun fromJson(o: JSONObject): Session {
                val s = Session(o.getString("id"), o.optString("kind", "call"), o.getLong("start_ms"), o.optLong("end_ms"))
                s.meDone = o.optBoolean("me_done")
                s.lang = o.optString("lang", "auto")
                s.kept = o.optBoolean("kept")
                s.forSound = o.optBoolean("for_sound")
                s.otherGender = o.optString("other_gender")
                s.about = o.optString("about")
                s.transcript = o.optString("transcript", "live")
                s.target = o.optString("target", "ru")
                s.speed = Speed.fromJson(o.optJSONObject("speed"))
                s.second = o.optString("second")
                s.secondDone = o.optBoolean("second_done")
                s.secondSeconds = o.optDouble("second_seconds", 0.0)
                s.secondSpeed = Speed.fromJson(o.optJSONObject("second_speed"))
                o.optJSONArray("lines")?.let { a ->
                    for (i in 0 until a.length()) a.getJSONObject(i).let {
                        s.lines += Line(it.getInt("id"), it.getString("side"), it.getDouble("at"), it.getString("he"), it.getString("ru"),
                            it.optBoolean("final"), it.optString("lang", "he"), it.optString("orig"), it.optString("ru2"), it.optBoolean("doubt"), it.optString("note"))
                    }
                }
                o.optJSONArray("presses")?.let { a ->
                    for (i in 0 until a.length()) a.getJSONObject(i).let {
                        s.presses += Press(it.getString("digit").first(), it.optString("label"), it.getDouble("at"))
                    }
                }
                return s
            }
        }
    }

    private val sessions = mutableListOf<Session>()
    /** The talks whose files could not be read (their ids): said on the screen, never dropped in silence. */
    @Volatile var broken: List<String> = emptyList()
        private set

    init {
        dir.listFiles { f -> f.name.endsWith(".json") }?.forEach { f ->
            runCatching { sessions += Session.fromJson(JSONObject(f.readText())) }.onFailure { broken = broken + f.name.removeSuffix(".json") }
        }
        sessions.sortByDescending { it.startMs }
    }

    @Synchronized fun all(): List<Session> = sessions.toList()
    @Synchronized fun get(id: String): Session? = sessions.firstOrNull { it.id == id }

    /** Keeps the session in memory alone, until the app's process ends. */
    @Synchronized
    fun hold(s: Session) {
        if (sessions.none { it === s }) {
            sessions.removeAll { it.id == s.id }
            sessions += s
            sessions.sortByDescending { it.startMs }
        }
    }

    @Synchronized
    fun save(s: Session, json: String = s.toJson().toString()) {
        hold(s)
        dir.mkdirs()
        val tmp = File(dir, "${s.id}.json.tmp")
        tmp.writeText(json)
        if (!tmp.renameTo(File(dir, "${s.id}.json"))) {
            tmp.delete()
            throw java.io.IOException("history file not replaced")
        }
    }

    /** The files that could not be read go (asked first on the screen). */
    @Synchronized
    fun deleteBroken() {
        broken = broken.filterNot { File(dir, "$it.json").let { f -> f.delete() || !f.exists() } }
    }

    /** The file goes, the session stays in memory (its recording failed at the start, and nothing else is kept). */
    @Synchronized
    fun forget(id: String) { File(dir, "$id.json").delete() }

    @Synchronized
    fun delete(id: String) {
        sessions.removeAll { it.id == id }
        File(dir, "$id.json").delete()
    }
}
