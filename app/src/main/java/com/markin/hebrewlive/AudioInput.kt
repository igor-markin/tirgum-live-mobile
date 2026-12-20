package com.markin.hebrewlive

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
class MicInput(private val audioManager: AudioManager, listen: Listen = Listen.USUAL, backAddress: String? = null) : AudioInput {
    private val record = AudioRecord(
        MediaRecorder.AudioSource.VOICE_RECOGNITION, AudioInput.RATE,
        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        maxOf(AudioRecord.getMinBufferSize(AudioInput.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), AudioInput.RATE * 2),
    )
    val ok = record.state == AudioRecord.STATE_INITIALIZED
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
        if (ok) {
            audioManager.registerAudioRecordingCallback(watcher, null)
            label = prefer(listen, backAddress)
            record.startRecording()
            if (listen == Listen.BACK && label != REFUSED) record.routedDevice?.address.let { got ->
                Trace.event("listen", "choice" to listen.key, "routed" to got)
                label = if (got == backAddress) "${listen.sign} задний микрофон" else REFUSED
            }
            silenced = audioManager.activeRecordingConfigurations.firstOrNull { it.clientAudioSessionId == session }?.isClientSilenced == true
        } else {
            record.release()
        }
    }

    /** Asks Android for the microphone of [listen]; what the screen says of it. A refusal leaves the usual microphone. */
    private fun prefer(listen: Listen, backAddress: String?): String {
        if (listen == Listen.USUAL) return "микрофон"
        val ok = runCatching {
            if (listen == Listen.BACK) audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
                .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC && it.address == backAddress }?.let { record.setPreferredDevice(it) } == true
            else record.setPreferredMicrophoneDirection(MicrophoneDirection.MIC_DIRECTION_AWAY_FROM_USER)
        }.getOrDefault(false)
        Trace.event("listen", "choice" to listen.key, "ok" to ok)
        return if (!ok) REFUSED else if (listen == Listen.BACK) "${listen.sign} задний микрофон" else "${listen.sign} слушаю собеседника, Android принял просьбу"
    }

    override fun read(out: ShortArray): Int = record.read(out, 0, out.size).let { if (it < 0) 0 else it }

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
