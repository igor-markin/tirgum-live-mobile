package app.tirgumlive

import android.content.Context

/** One thing made by others: `covers` says which dependency or asset it stands for (checked by LicensesTest). */
data class License(val section: String, val covers: String, val name: String, val licence: String, val project: String, val text: String)

/** assets/licenses.tsv: the one list behind the About page and THIRD_PARTY_NOTICES.md. */
object Licenses {
    /** Inside the APK (models, data), downloaded by the user, libraries, on the owner's Mac only. */
    val SECTIONS = listOf("app", "download", "library", "mac")

    fun parse(tsv: String): List<License> = tsv.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }
        .map { it.split('\t') }.map { License(it[0], it[1], it[2], it[3], it[4], it[5]) }.toList()

    fun load(context: Context): List<License> = parse(context.assets.open("licenses.tsv").bufferedReader().use { it.readText() })
}
