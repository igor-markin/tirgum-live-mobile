package app.tirgumlive

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.media.MicrophoneDirection

/** 16 kHz mono 16-bit audio: the microphone or, during a call, the call via the app's shell process. */
interface AudioInput {
    val label: String
    val silenced: Boolean
    /** Fills `out` with up to 100 ms of samples; -1 when the input has ended. */
    fun read(out: ShortArray): Int
    fun close()

    companion object {
        /** The one rate of every input, the recording and the Mac's stream. */
        const val RATE = 16000
    }
}

@SuppressLint("MissingPermission")
class MicInput(private val audioManager: AudioManager, listen: Listen = Listen.USUAL) : AudioInput {
    /** Ten seconds of buffer: a slow translation must not cost words. One second where the phone does not give that much. */
    private val record = made(10).let { if (it.state == AudioRecord.STATE_INITIALIZED) it else { it.release(); made(1) } }

    private fun made(seconds: Int) = AudioRecord(
        MediaRecorder.AudioSource.VOICE_RECOGNITION, AudioInput.RATE,
        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        maxOf(AudioRecord.getMinBufferSize(AudioInput.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), AudioInput.RATE * 2 * seconds),
    )
    /** The microphone records; false when Android did not give it, and then it is let go already. */
    var ok = record.state == AudioRecord.STATE_INITIALIZED
        private set
    private val session = record.audioSessionId
    @Volatile override var silenced = false
        private set
    override var label = "микрофон"
        private set
    private val watcher = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
            configs.firstOrNull { it.clientAudioSessionId == session }?.let { silenced = it.isClientSilenced }
        }
    }

    init {
        var back: AudioDeviceInfo? = null
        if (ok) {
            audioManager.registerAudioRecordingCallback(watcher, null)
            back = if (listen == Listen.BACK) MicCheck.back(audioManager) else null
            label = prefer(listen, back)
            runCatching { record.startRecording() }.onFailure { Trace.error("mic_start", it) }
            // another app may hold the microphone: started, but not recording
            ok = record.recordingState == AudioRecord.RECORDSTATE_RECORDING
        }
        if (ok) {
            if (listen == Listen.BACK && label != REFUSED) record.routedDevice?.address.let { got ->
                Trace.event("listen", "choice" to listen.key, "routed" to got)
                label = if (got == back?.address) "${listen.sign} задний микрофон" else REFUSED
            }
            silenced = audioManager.activeRecordingConfigurations.firstOrNull { it.clientAudioSessionId == session }?.isClientSilenced == true
        } else {
            runCatching { audioManager.unregisterAudioRecordingCallback(watcher) }
            record.release()
        }
    }

    /** Asks Android for the microphone of [listen]; what the screen says of it. A refusal leaves the usual microphone. */
    private fun prefer(listen: Listen, back: AudioDeviceInfo?): String {
        if (listen == Listen.USUAL) return "микрофон"
        val ok = runCatching {
            if (listen == Listen.BACK) back != null && record.setPreferredDevice(back)
            else record.setPreferredMicrophoneDirection(MicrophoneDirection.MIC_DIRECTION_AWAY_FROM_USER)
        }.getOrDefault(false)
        Trace.event("listen", "choice" to listen.key, "ok" to ok)
        return if (!ok) REFUSED else if (listen == Listen.BACK) "${listen.sign} задний микрофон" else "${listen.sign} слушаю собеседника, Android принял просьбу"
    }

    /** An error (the audio server restarted, the device is gone) ends this input: the loop opens a new one. */
    override fun read(out: ShortArray): Int = record.read(out, 0, out.size).let { if (it < 0) { Trace.event("mic_read", "error" to it); -1 } else it }

    private companion object { const val REFUSED = "обычный микрофон, ✕ Android не дал выбрать" }

    private var closed = false

    override fun close() {
        if (!ok || closed) return
        closed = true
        audioManager.unregisterAudioRecordingCallback(watcher)
        try {
            record.stop()
        } catch (_: Throwable) {
        }
        record.release()
    }
}

/** What is wrong with the microphone of a session, said on its screen and in the notification. */
enum class MicTrouble(val text: Int) {
    /** Android gives silence: another app took the microphone, or this one went to the background without the right to it. */
    SILENCED(R.string.mic_silenced),
    /** It could not be opened, or stopped at once, several times in a row. */
    LOST(R.string.mic_lost),
}

/**
 * When to open an input that ended: the first time at once (a change of the route ends it and costs no words), then every
 * [PAUSE_MS]; after [MOST] times in a row without a sound [lost] is told, and again when it is heard.
 */
class Reopening(private val sleep: (Long) -> Unit = Thread::sleep, private val lost: (Boolean) -> Unit) {
    private var failed = 0

    /** It ended or did not open. */
    fun failed(opened: Boolean) {
        failed++
        if (failed == MOST) lost(true)
        if (failed > 1 || !opened) sleep(PAUSE_MS)
    }

    fun heard() {
        if (failed >= MOST) lost(false)
        failed = 0
    }

    companion object {
        const val PAUSE_MS = 1000L
        const val MOST = 3
    }
}
