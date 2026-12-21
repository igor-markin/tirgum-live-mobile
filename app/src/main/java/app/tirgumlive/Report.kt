package app.tirgumlive

import android.content.Intent
import android.net.Uri

/**
 * «Сообщить о проблеме»: the letter is made on the phone, shown to the user in full and opened in the user's own mail
 * app. Nothing is sent by Tirgum itself.
 */
data class Report(
    val version: String,
    val android: String,
    val phone: String,
    val mode: String,
    val pack: String,
    /** The session it is about (the one going on, else the last one since the app opened); null: there was none. */
    val seconds: Long? = null,
    val phrases: List<Pair<String, String>> = emptyList(),
    val memory: String = "",
    val errors: List<String> = emptyList(),
) {
    /** The letter's text, exactly as the screen shows it. */
    fun text(what: String, withPhrases: Boolean): String = buildString {
        appendLine(what.trim().ifEmpty { tr(R.string.report_no_words) })
        appendLine()
        appendLine(tr(R.string.report_version, version))
        appendLine(tr(R.string.report_android, android))
        appendLine(tr(R.string.report_phone, phone))
        appendLine(tr(R.string.report_mode, mode))
        appendLine(tr(R.string.report_pack, pack))
        appendLine(if (seconds == null) tr(R.string.report_no_session) else tr(R.string.report_session, "%d:%02d".format(seconds / 60, seconds % 60), phrases.size))
        appendLine(tr(R.string.report_memory, memory))
        appendLine(if (errors.isEmpty()) tr(R.string.report_no_errors) else tr(R.string.report_errors, errors.size))
        errors.takeLast(MAX_ERRORS).forEach { appendLine("· $it") }
        if (withPhrases && phrases.isNotEmpty()) {
            appendLine()
            appendLine(tr(R.string.report_phrases))
            // the newest that fit: a letter is passed to the mail app in one piece, and Android limits its size
            var left = MAX_CHARS
            val shown = phrases.asReversed().takeWhile { (he, out) -> left -= he.length + out.length + 4; left >= 0 }.asReversed()
            if (shown.size < phrases.size) appendLine(tr(R.string.report_phrases_last, shown.size, phrases.size))
            for ((he, out) in shown) { appendLine(); appendLine(he); appendLine(out) }
        }
    }.trimEnd()

    companion object {
        const val TO = "igor.markin.se@gmail.com"
        const val MAX_CHARS = 100_000
        const val MAX_ERRORS = 10

        /** Opens the letter in a mail app: the selector keeps every other app out of the choice. */
        fun mail(subject: String, text: String): Intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_EMAIL, arrayOf(TO))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
            selector = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
        }
    }
}
