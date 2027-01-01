package app.tirgumlive

import android.content.Context
import android.media.AudioManager
import android.os.Looper
import app.tirgumlive.shell.ShellLink
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Without Telecom the button mutes the whole phone's microphone: after the call it is on again. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ru-rRU", application = App::class)
class MicBackTest {
    /** The phone's own mute is set by the shell process, which the speakerphone trial does not have. */
    @org.junit.Before fun allParts() { Parts.micCalls = false }
    @org.junit.After fun asBuilt() { Parts.micCalls = BuildConfig.SPEAKER_CALL }
    private val app = ApplicationProvider.getApplicationContext<App>()
    private val muted = java.util.Collections.synchronizedList(mutableListOf<Boolean>())

    private fun wait(what: () -> Boolean): Boolean {
        val until = System.currentTimeMillis() + 5_000
        while (!what() && System.currentTimeMillis() < until) { Thread.sleep(10); shadowOf(Looper.getMainLooper()).idle() }
        return what()
    }

    @Test fun theMicrophoneComesBackAfterTheCall() {
        val service = object : ICallAudio.Default() {
            override fun micMute(on: Boolean): String { muted += on; return "mic muted $on, mode 2" }
            private val binder = android.os.Binder()
            override fun asBinder() = binder
        }
        service.asBinder().let { b -> (b as android.os.Binder).attachInterface(service, "app.tirgumlive.ICallAudio") }
        ShellLink.accept(app, service.asBinder(), ShellLink.token(app), BuildConfig.VERSION_CODE)
        val audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.mode = AudioManager.MODE_IN_CALL
        val core = App.core
        core.micToggle()
        assertTrue(wait { muted.toList() == listOf(true) })
        core.callsChanged()
        Thread.sleep(100)
        assertEquals("the call goes on", listOf(true), muted.toList())
        audio.mode = AudioManager.MODE_NORMAL
        core.callsChanged()
        assertTrue("$muted", wait { muted.toList() == listOf(true, false) })
        wait { !app.getSharedPreferences("app", 0).getBoolean("phone_muted", true) }
        core.callsChanged(); Thread.sleep(100)
        assertEquals("once", listOf(true, false), muted.toList())
    }
}
