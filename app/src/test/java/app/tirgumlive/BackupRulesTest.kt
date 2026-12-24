package app.tirgumlive

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

/** Talks and recordings go neither to a backup nor to a new phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class BackupRulesTest {
    @Test fun nothingIsTaken() {
        val x = ApplicationProvider.getApplicationContext<android.app.Application>().resources.getXml(R.xml.data_extraction_rules)
        val out = mutableMapOf<String, MutableSet<String>>()
        var part = ""
        while (x.next() != XmlPullParser.END_DOCUMENT) if (x.eventType == XmlPullParser.START_TAG) when (x.name) {
            "cloud-backup", "device-transfer" -> { part = x.name; out[part] = mutableSetOf() }
            "exclude" -> { assertEquals(".", x.getAttributeValue(null, "path")); out.getValue(part) += x.getAttributeValue(null, "domain") }
            "include" -> throw AssertionError("something is taken")
        }
        val all = setOf("root", "file", "database", "sharedpref", "external", "device_root", "device_file", "device_database", "device_sharedpref")
        assertEquals(mapOf("cloud-backup" to all, "device-transfer" to all), out.toMap())
    }
}
