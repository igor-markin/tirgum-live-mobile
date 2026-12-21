package app.tirgumlive

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * The interface's language is the app's own choice, not the phone's: Russian, since every translation is into Russian; English
 * for who asks in the settings. Every context that shows a text goes through [wrap].
 */
object Lang {
    private const val PREF = "lang"
    private fun prefs(context: Context) = context.getSharedPreferences("app", Context.MODE_PRIVATE)

    /** "ru" or "en". */
    fun code(context: Context): String = if (prefs(context).getString(PREF, "ru") == "en") "en" else "ru"

    fun choose(context: Context, code: String) {
        prefs(context).edit().putString(PREF, code).apply()
        Texts.context = context
    }

    /** For dates and numbers on the screen. */
    @Volatile var locale: Locale = Locale("ru"); private set

    /** [base] with the app's language; all else (night, text size, screen) stays the phone's. */
    fun wrap(base: Context): Context {
        val l = Locale(code(base))
        locale = l
        return base.createConfigurationContext(Configuration().apply { fontScale = 0f; setLocale(l) })
    }
}

/** The interface's words (res/values, res/values-ru) for code outside a composable: notes, notifications, files. */
@SuppressLint("StaticFieldLeak")      // the application's context
object Texts {
    var context: Context? = null
        set(value) { field = value?.applicationContext?.let(Lang::wrap) }
}

/** The text `id` in the app's language ([Lang]); "" before the app has a context. */
fun tr(id: Int, vararg args: Any): String = Texts.context?.let { if (args.isEmpty()) it.getString(id) else it.getString(id, *args) }.orEmpty()

/** The text of a count: «Остался 1 шаг», «Осталось 3 шага». */
fun trn(id: Int, n: Int): String = Texts.context?.resources?.getQuantityString(id, n, n).orEmpty()
