package app.tirgumlive

import app.tirgumlive.live.FinalText
import app.tirgumlive.live.LiveText
import app.tirgumlive.live.TranslatorText
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/** The model of «Точный»: one phrase at a time; null when it has no answer. [cancel] stops the phrase it works on. */
interface PhraseModel {
    fun translate(prompt: String, maxTokens: Int): String?
    fun cancel()
}

/**
 * The final pass of «Точный», beside the live drafts and never in their way: a settled phrase waits here for the model's
 * text. After [waitMs] it keeps Bergamot's, so a slow phone shows its phrases a little later and loses none. One phrase waits
 * beside the one in work: when a newer one comes, the older keeps Bergamot's at once, so a fast talk builds no queue.
 */
class Finals(private val model: PhraseModel, private val waitMs: Long = WAIT_MS, private val polish: (String, String) -> String = { _, ru -> ru },
             private val trace: (Map<String, Any?>) -> Unit = {}, private val out: (id: Int, ru: String) -> Unit) {
    private class Phrase(val id: Int, val he: String, val draft: String, val at: Long) { var done = false }

    private val worker = Executors.newSingleThreadExecutor { Thread(it, "final-mt") }
    private val timer: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { Thread(it, "final-mt-late") }
    @Volatile private var closed = false
    @Volatile private var now: Phrase? = null
    /** Phrases without their text, oldest first: the first is in work or about to be. */
    private val waiting = ArrayDeque<Phrase>()

    /** Phrase [id] settled as [draft]. */
    fun submit(id: Int, he: String, draft: String) {
        if (closed) return
        val p = Phrase(id, he, draft, System.nanoTime())
        // a dictated number is digits as heard, a word or two of noise is not worth the wait
        if (LiveText.dictatedDigits(he) != null || !LiveText.speech(he)) { finish(p, FinalText.Taken(draft, "skipped")); return }
        val older = synchronized(waiting) { waiting.drop(1).also { waiting.removeAll(it); waiting += p } }
        older.forEach { finish(it, FinalText.Taken(it.draft, "behind")) }
        timer.schedule({ if (finish(p, FinalText.Taken(draft, "late")) && now === p) model.cancel() }, waitMs, TimeUnit.MILLISECONDS)
        worker.execute { try { run(p) } finally { synchronized(waiting) { waiting.remove(p) } } }
    }

    /** Nobody waits for the model any more: every phrase that has not got its text keeps the draft. */
    fun giveUp() {
        val all = synchronized(waiting) { waiting.toList() }
        all.forEach { finish(it, FinalText.Taken(it.draft, "fast")) }
        if (now != null) model.cancel()
    }

    private fun run(p: Phrase) {
        if (closed || synchronized(p) { p.done }) return
        now = p
        val source = TranslatorText.hebrew(p.he)
        val taken = try {
            FinalText.take(p.he, source, p.draft, model.translate(FinalText.prompt(source, FinalText.terms(p.he)), FinalText.maxTokens(source)))
                { polish(p.he, it) }
        } catch (e: Throwable) {
            FinalText.Taken(p.draft, "error: ${e.message?.take(120)}")
        }
        now = null
        finish(p, taken)
    }

    private fun finish(p: Phrase, t: FinalText.Taken): Boolean {
        synchronized(p) { if (p.done) return false; p.done = true }
        if (closed) return false
        trace(mapOf("ev" to "final_mt", "card" to p.id, "he" to p.he, "ru_bergamot" to p.draft, "ru_final" to t.ru, "why" to t.why,
            "ms" to (System.nanoTime() - p.at) / 1_000_000))
        out(p.id, t.ru)
        return true
    }

    fun close() {
        closed = true
        if (now != null) model.cancel()
        worker.shutdown(); timer.shutdownNow()
    }

    companion object {
        /** Past this a phrase is no longer worth waiting for: the talk has gone on. */
        const val WAIT_MS = 8000L
    }
}
