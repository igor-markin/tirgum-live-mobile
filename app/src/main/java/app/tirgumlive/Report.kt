package app.tirgumlive

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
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
    /** The bytes of that session's sound file; null: it was not recorded, or the session still goes on ([going]). */
    val sound: Long? = null,
    val going: Boolean = false,
    /** The app, the phone and the last session in numbers ([Diagnostics]); the last events, without a word said ([Trace.log]). */
    val details: List<String> = emptyList(),
    val session: List<String> = emptyList(),
    val log: List<String> = emptyList(),
    /** The other side of the last call as the phone knows it, a name or a number; null: no call, or not known. */
    val contact: String? = null,
) {
    /** Minutes of the end of the sound that a letter can take; null: all of it. */
    val soundMinutes: Long? get() = sound?.let { SoundTail.seconds(it, seconds ?: 0) }?.let { (it / 60).coerceAtLeast(1) }
    /** What the letter carries of the sound, MB. */
    val soundMb: String get() = "%.1f".format(Lang.locale, minOf(sound ?: 0, SoundTail.MAX) / 1e6)
    val phrasesKb: Long get() = phrases.sumOf { (he, out) -> he.length + out.length + 4 }.coerceAtMost(MAX_CHARS) * 2L / 1000 + 1

    /** The letter's text, exactly as the screen shows it. What people said, their voices and the other side's name go in only when asked for. */
    fun text(what: String, withPhrases: Boolean = false, withSound: Boolean = false, withContact: Boolean = false): String = buildString {
        appendLine(what.trim().ifEmpty { tr(R.string.report_no_words) })
        appendLine()
        appendLine(tr(R.string.report_version, version))
        appendLine(tr(R.string.report_android, android))
        appendLine(tr(R.string.report_phone, phone))
        appendLine(tr(R.string.report_mode, mode))
        appendLine(tr(R.string.report_pack, pack))
        appendLine(if (seconds == null) tr(R.string.report_no_session) else tr(R.string.report_session, "%d:%02d".format(seconds / 60, seconds % 60), phrases.size))
        appendLine(tr(R.string.report_memory, memory))
        details.forEach { appendLine(it) }
        appendLine(if (errors.isEmpty()) tr(R.string.report_no_errors) else tr(R.string.report_errors, errors.size))
        errors.takeLast(MAX_ERRORS).forEach { appendLine("· $it") }
        if (session.isNotEmpty()) {
            appendLine()
            appendLine(tr(R.string.report_numbers))
            session.forEach { appendLine(it) }
        }
        if (withContact && contact != null) { appendLine(); appendLine(tr(R.string.report_contact, contact)) }
        if (withSound && sound != null) {
            appendLine()
            appendLine(soundMinutes?.let { tr(R.string.report_sound_tail, it, soundMb) } ?: tr(R.string.report_sound, soundMb))
        }
        if (withPhrases && phrases.isNotEmpty()) {
            appendLine()
            appendLine(tr(R.string.report_phrases))
            // the newest that fit: a letter is passed to the mail app in one piece, and Android limits its size
            var left = MAX_CHARS
            val shown = phrases.asReversed().takeWhile { (he, out) -> left -= he.length + out.length + 4; left >= 0 }.asReversed()
            if (shown.size < phrases.size) appendLine(tr(R.string.report_phrases_last, shown.size, phrases.size))
            for ((he, out) in shown) { appendLine(); appendLine(he); appendLine(out) }
        }
        if (log.isNotEmpty()) {
            appendLine()
            appendLine(tr(R.string.report_log))
            log.forEach { appendLine(it) }
        }
    }.trimEnd()

    companion object {
        const val TO = "igor.markin.se@gmail.com"
        const val MAX_CHARS = 100_000
        const val MAX_ERRORS = 10
        /** Events of the journal in a letter. */
        const val LOG_LINES = 80

        /**
         * The letter for a mail app. Without the sound it is a mailto: letter, which only mail apps take. A file needs
         * ACTION_SEND, which every messenger takes too, so it goes to one of [mailApps]: with none it cannot be sent.
         * (ACTION_SEND with a mailto: selector finds no app on Android 17: the type of the letter joins the selector.)
         */
        fun mail(subject: String, text: String, sound: Uri? = null, mime: String? = null, mailApps: List<String> = emptyList()): Intent {
            fun Intent.letter() = apply {
                putExtra(Intent.EXTRA_EMAIL, arrayOf(TO))
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, text)
            }
            if (sound == null) return Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$TO")).letter()
                .let { if (mailApps.size > 1) Intent.createChooser(it, null) else it }
            if (mailApps.isEmpty()) throw ActivityNotFoundException("no mail app")
            val each = mailApps.map { app ->
                Intent(Intent.ACTION_SEND).letter().apply {
                    type = mime ?: "application/octet-stream"
                    putExtra(Intent.EXTRA_STREAM, sound)
                    clipData = ClipData.newRawUri(null, sound)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    setPackage(app)
                }
            }
            if (each.size == 1) return each[0]
            return Intent.createChooser(each[0], null).putExtra(Intent.EXTRA_INITIAL_INTENTS, each.drop(1).toTypedArray())
        }

        /** The same letter for any app, when the phone has no mail app. */
        fun share(subject: String, text: String, sound: Uri? = null, mime: String? = null): Intent =
            Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = mime ?: "text/plain"
                putExtra(Intent.EXTRA_EMAIL, arrayOf(TO))
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, text)
                if (sound != null) { putExtra(Intent.EXTRA_STREAM, sound); clipData = ClipData.newRawUri(null, sound); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            }, null)

        /** The apps that take a mailto: letter (the manifest's queries let the app see them). */
        fun mailApps(context: Context): List<String> = context.packageManager
            .queryIntentActivities(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")), 0)
            .map { it.activityInfo.packageName }.distinct()
    }
}
