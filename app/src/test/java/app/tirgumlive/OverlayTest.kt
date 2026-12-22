package app.tirgumlive

import android.content.pm.PackageManager
import android.view.WindowManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** A ringing call is answered in the dialer as usual, whatever the app shows over it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class OverlayTest {
    @Suppress("DEPRECATION")
    @Test fun touchesBesideTheButtonGoToTheDialer() {
        assertTrue(Overlay.FLAGS and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        assertTrue("seen on a locked phone", Overlay.FLAGS and WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED != 0)
    }

    /** A second activity over the dialer would take its touches (22.12). */
    @Test fun nothingButTheAppItselfIsAnActivity() {
        val app = RuntimeEnvironment.getApplication()
        val own = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_ACTIVITIES).activities.orEmpty()
            .map { it.name }.filter { it.startsWith("app.tirgumlive.") && !it.endsWith("LanguageActivity") }
        assertEquals(listOf("app.tirgumlive.MainActivity"), own)
    }
}
