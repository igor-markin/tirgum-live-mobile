package app.tirgumlive

import android.annotation.SuppressLint
import android.content.Context

/** The interface's words (res/values, res/values-ru) for code outside a composable: notes, notifications, files. */
@SuppressLint("StaticFieldLeak")      // the application's context
object Texts {
    var context: Context? = null
        set(value) { field = value?.applicationContext }
}

/** The text `id` in the phone's language (Russian, else English); "" before the app has a context. */
fun tr(id: Int, vararg args: Any): String = Texts.context?.let { if (args.isEmpty()) it.getString(id) else it.getString(id, *args) }.orEmpty()

/** The text of a count: «Остался 1 шаг», «Осталось 3 шага». */
fun trn(id: Int, n: Int): String = Texts.context?.resources?.getQuantityString(id, n, n).orEmpty()
