package app.tirgumlive

import app.tirgumlive.live.ClauseMt
import app.tirgumlive.live.FinalText
import app.tirgumlive.live.Genders
import app.tirgumlive.live.LiveSettings
import app.tirgumlive.live.LiveText
import app.tirgumlive.live.RawModel
import app.tirgumlive.live.TranslatorText

/** Loads the model of «Улучшить» and translates with it. */
interface ImproveModel : PhraseModel {
    fun load(): Boolean
}

/** Why «Улучшить» stopped before the end; what is done stays, and it goes on from there. */
enum class ImproveStop { USER, HEAT, MEMORY, NOT_LOADED, FAILED }

/**
 * «Улучшить»: the Hebrew of a saved talk translated once more by the model of «Точный» ([GemmaMt]), after the talk and without
 * its hurry: no phrase is dropped for being late. The first translation stays in `ru`, the new one goes to `ru2`, which the
 * screen and the files show ([CallText.translation]). Where the model's text is turned down ([FinalText.take]), `ru2` is the first one.
 */
object Improve {
    const val MODEL = "gemma-4-e4b"
    /** A rough time for a phrase, in seconds; the screen says from it about how long a talk will take. */
    const val PHRASE_S = 3.0
    /** So many errors one after another: the model is broken, not the phrase. */
    private const val ERRORS = 3

    /** The lines that have a Hebrew phrase to translate. */
    fun lines(s: History.Session): List<History.Line> =
        if (s.target != "ru") emptyList()
        else s.lines.filter { it.lang == "he" && it.side != "me" && !it.notHebrew && it.he.isNotBlank() && it.ru.isNotBlank() &&
            LiveText.dictatedDigits(it.he) == null && LiveText.speech(it.he) }

    /** Those still without the second translation. */
    fun left(s: History.Session): List<History.Line> = lines(s).filter { it.ru2.isBlank() }

    fun minutes(phrases: Int): Int = Math.ceil(phrases * PHRASE_S / 60).toInt().coerceAtLeast(1)

    /** The genders and greetings of this talk, as the live final text has them ([PhoneEngine]). */
    fun polish(s: History.Session): (String, String) -> String {
        val call = s.kind == "call"
        val none = object : RawModel {
            override fun chunk(text: String, forced: String, close: Boolean, upto: Int?, from: String, to: String): String? = null
            override fun lastCallInfo(): Map<String, Any?> = emptyMap()
        }
        val mt = ClauseMt(none) {}
        mt.genders = { if (call) Genders(s.otherGender.ifEmpty { null }, LiveSettings.me, oneToOne = true) else Genders() }
        return mt::polish
    }

    /**
     * Translates [lines] one by one; [stop] is asked before each and after each answer, [done] gets a line with its new text.
     * Null: every line is done.
     */
    fun run(lines: List<History.Line>, model: ImproveModel, polish: (String, String) -> String, stop: () -> ImproveStop?,
            done: (History.Line, String) -> Unit): ImproveStop? {
        stop()?.let { return it }
        if (!model.load()) return stop() ?: ImproveStop.NOT_LOADED
        var errors = 0
        for (l in lines) {
            stop()?.let { return it }
            val source = TranslatorText.hebrew(l.he)
            val answer = runCatching { model.translate(FinalText.prompt(source, FinalText.terms(l.he)), FinalText.maxTokens(source)) }
            stop()?.let { return it }                // an answer cut short by the stop is not one
            if (answer.isFailure) {
                Trace.event("improve", "line" to l.id, "why" to "error: ${answer.exceptionOrNull()?.message?.take(120)}")
                if (++errors == ERRORS) return ImproveStop.FAILED
                continue
            }
            errors = 0
            done(l, runCatching { FinalText.take(l.he, source, l.ru, answer.getOrNull()) { polish(l.he, it) }.ru }.getOrDefault(l.ru).ifBlank { l.ru })
        }
        return if (errors > 0) ImproveStop.FAILED else null
    }
}
