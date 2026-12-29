package app.tirgumlive

import android.media.AudioManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** «Завершить» where Telecom has not given the app the call: the call goes on, so the translation must too, and the user is told. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ru-rRU", application = App::class)
class HangUpTest {
    private val audio = ApplicationProvider.getApplicationContext<App>().getSystemService(AudioManager::class.java)
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @After fun end() { audio.mode = AudioManager.MODE_NORMAL; App.core.stopSession(); idle() }

    @Test fun theCallThatGoesOnIsNotHidden() {
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(10))
        audio.mode = AudioManager.MODE_IN_CALL
        App.core.translateCall(); idle()
        assertEquals("call", App.core.sessionKind)
        App.core.hangUp(); idle()
        assertEquals("the translation goes on", "call", App.core.sessionKind)
        assertEquals(tr(R.string.hang_up_failed), App.core.state.note)
        audio.mode = AudioManager.MODE_NORMAL
        App.core.hangUp(); idle()
        assertNull("the call is over: only our session was left", App.core.sessionKind)
    }
}
