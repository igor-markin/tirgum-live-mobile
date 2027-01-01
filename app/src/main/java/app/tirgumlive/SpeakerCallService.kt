package app.tirgumlive

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.media.AudioManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The speakerphone trial (-PspeakerCall; no other build declares this service). During a call Android gives an ordinary app silence
 * instead of the microphone, but not one whose accessibility service is on and that records VOICE_RECOGNITION, as [MicInput] does
 * (https://developer.android.com/media/platform/sharing-audio-input). The service does nothing else: it asks for no events and no window content.
 */
class SpeakerCallService : AccessibilityService() {
    /** For the journal: a phone call, a messenger's call or none, beside what the microphone gave. */
    private val modes = AudioManager.OnModeChangedListener { mode -> Trace.event("speaker_mode", "audio_mode" to mode, "session" to App.core.sessionKind) }
    private val audio get() = getSystemService(AudioManager::class.java)

    override fun onServiceConnected() {
        if (on) return
        on = true
        audio.addOnModeChangedListener(mainExecutor, modes)
        Trace.event("speaker_service", "on" to true, "audio_mode" to audio.mode)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        off()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        off()
        super.onDestroy()
    }

    private fun off() {
        if (!on) return
        on = false
        audio.removeOnModeChangedListener(modes)
        Trace.event("speaker_service", "on" to false)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    companion object {
        /** Android has the service running now; the screens follow. On the main thread. */
        var on by mutableStateOf(false)
            internal set
    }
}
