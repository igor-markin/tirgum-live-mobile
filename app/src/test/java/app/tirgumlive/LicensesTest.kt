package app.tirgumlive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Every part made by others has a row in licenses.tsv, checked against what the release build takes in. */
class LicensesTest {
    private val rows = Licenses.parse(File("src/main/assets/licenses.tsv").readText())
    private val covers = rows.map { it.covers }.filter { it.isNotEmpty() }

    @Test fun everyGradleDependencyHasALicence() {
        val modules = File("build/release-modules.txt").readLines().filter { it.isNotBlank() }
        assertTrue(modules.size > 50)
        // «group» covers the group, «group.» also the groups under it, «group:name» one module
        fun covered(module: String) = covers.any { c ->
            if (c.endsWith(".")) module.startsWith(c) else module.startsWith("$c:") }
        assertEquals(emptyList<String>(), modules.filterNot(::covered))
        // and no row for a library that has left
        val groups = covers.filter { ' ' !in it && '/' !in it }
        assertEquals(emptyList<String>(), groups.filterNot { c -> modules.any { m -> if (c.endsWith(".")) m.startsWith(c) else m.startsWith("$c:") } })
    }

    @Test fun everyBundledFileHasALicence() {
        for (f in File("libs").listFiles().orEmpty()) assertTrue(f.name, covers.any { it.startsWith("libs/") && "libs/${f.name}".startsWith(it) })
        val own = setOf("tirgum-core", "terms-app.tsv", "licenses.tsv")
        for (f in File("src/main/assets").listFiles().orEmpty().filter { it.name !in own }) assertTrue(f.name, covers.any { it.startsWith("assets/${f.name}") })
        for (f in File("src/main/res/font").listFiles().orEmpty()) assertTrue(f.name, "res/font/${f.nameWithoutExtension}" in covers)
        val fetch = File("../scripts/fetch-deps.sh").readText()
        for (key in listOf("TRANSLATIONS_COMMIT", "ASR_REPO")) {
            val value = Regex("$key=(\\S+)").find(fetch)!!.groupValues[1]
            assertTrue("$key $value", covers.any { value in it })
        }
    }

    @Test fun everyDownloadedModelHasALicence() {
        val models = LangPacks.LIVE + LangPacks.EXACT
        for (f in models.flatMap { it.files }) assertTrue(f.url, rows.any { it.section == "download" && f.url.startsWith(it.covers) })
    }

    @Test fun everyRowIsWhole() {
        for (r in rows) {
            assertTrue(r.name, r.section in Licenses.SECTIONS && r.name.isNotBlank() && r.licence.isNotBlank())
            assertTrue(r.name, r.project.startsWith("https://") && r.text.startsWith("https://"))
        }
        assertEquals(rows.size, rows.map { it.name }.toSet().size)
    }

    /** «Точный» is not offered in the public build: its model is not among what the user downloads. */
    @Test fun theListHasOnlyWhatThisBuildDownloads() {
        assertTrue(Licenses.shown(rows, exact = true).any { it.name.startsWith("Gemma") })
        assertEquals(listOf("Gemma 4 E4B (Google)"), (rows - Licenses.shown(rows, exact = false).toSet()).map { it.name })
    }

    @Test fun theNoticesAreTheSameList() {
        val notices = File("../THIRD_PARTY_NOTICES.md").readText()
        for (r in rows) assertTrue("run scripts/notices.py: ${r.name}", "| [${r.name}](${r.project}) | [${r.licence}](${r.text}) |" in notices)
        assertEquals(rows.size, notices.lines().count { it.startsWith("| [") })
    }
}
