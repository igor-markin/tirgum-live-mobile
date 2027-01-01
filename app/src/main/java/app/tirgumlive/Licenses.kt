package app.tirgumlive

import android.content.Context

/** One thing made by others: `covers` says which dependency or asset it stands for (checked by LicensesTest). */
data class License(val section: String, val covers: String, val name: String, val licence: String, val project: String, val text: String)

/** assets/licenses.tsv: the one list behind the About page and THIRD_PARTY_NOTICES.md. */
object Licenses {
    /** Inside the APK (models, data), downloaded by the user, libraries. What runs on the owner's Mac is not in the app, so not here. */
    val SECTIONS = listOf("app", "download", "library")

    fun parse(tsv: String): List<License> = tsv.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }
        .map { it.split('\t') }.map { License(it[0], it[1], it[2], it[3], it[4], it[5]) }.toList()

    /** What this build lets the user download: the model of «Точный» only where the mode is offered. */
    fun shown(all: List<License>, exact: Boolean): List<License> = all.filter { exact || LangPacks.EXACT.files.none { f -> it.section == "download" && f.url.startsWith(it.covers) } }

    fun load(context: Context): List<License> = parse(context.assets.open("licenses.tsv").bufferedReader().use { it.readText() })
}
