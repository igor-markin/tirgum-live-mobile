package com.markin.hebrewlive

import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.PlaybackParams
import android.os.SystemClock
import kotlin.concurrent.thread

/**
 * The translation read in Russian by the Mac (Silero since 18.12, BlueTTS on 17.12): the Mac sends each phrase's speech
 * as PCM ([MacLink] `voice`), already in the voice for the other side's gender, and it is played here one phrase after
 * another. The microphone's since 0.49.0 (was BluePlayer), a call's too since 0.54.0 (T-737).
 *
 * In a call it plays where the phone's voice does ([RuVoice.attributes]: accessibility speech, a volume of its own) and
 * stops at once when the call ends. The next phrase follows with no gap when it is there already.
 *
 * Behind the speaker: a phrase that waited is read faster, up to [MAX_RATE] with the pitch kept (Igor 17.12: «ускорить до
 * ×1,3»), and one that waited [RuVoice.SKIP_S] is skipped when a newer one waits. Silero's Russian is as long as the
 * Hebrew it translates (20.12, a menu of 180 s: 181 s of Russian), so the voice speeds up from the first wait on. The
 * phone voice's «Скорость» is not used.
 */
class MacVoice(context: Context) {
    private class Item(val id: Int, val pcm: ByteArray, val rate: Int, val inCall: Boolean, val at: Long)
    private val audio = context.getSystemService(AudioManager::class.java)
    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN") private val lock = Object()
    private val queue = ArrayDeque<Item>()
    private var worker: Thread? = null
    /** Raised by [stop]: the phrase being read belongs to an older number and ends at once. */
    @Volatile private var gen = 0
    @Volatile private var callGone = false
    /** 0–1, from the settings. */
    @Volatile var volume = 1f
    /** Told true when the voice starts reading to a call and false when it has nothing left (Core ducks the relay). */
    @Volatile var onSpeaking: ((Boolean) -> Unit)? = null
    private var speaking = false
    private fun speaking(on: Boolean) { if (speaking != on) { speaking = on; runCatching { onSpeaking?.invoke(on) } } }

    /** Reads the phrase `id` after the ones already waiting. `inCall`: to the call's earpiece or headset. */
    fun play(id: Int, pcm: ByteArray, rate: Int, inCall: Boolean) {
        if (pcm.size < 2 || rate <= 0 || (inCall && callGone)) return
        synchronized(lock) {
            queue.addLast(Item(id, pcm, rate, inCall, SystemClock.elapsedRealtime()))
            if (worker == null) worker = thread(name = "mac-voice", isDaemon = true) { loop() }
            lock.notifyAll()
        }
    }

    /** A new session. */
    fun reset() { stop(); callGone = false }

    /** The phone call was removed (CallWatch): silence now, and nothing more of this session. */
    fun hangUp() {
        if (callGone) return
        callGone = true
        Trace.event("mac_voice_hangup", "by" to "telecom")
        stop()
    }

    fun stop() { synchronized(lock) { gen++; queue.clear(); lock.notifyAll() } }

    private fun loop() {
        while (true) {
            var newer = 0
            var g = 0
            val item = synchronized(lock) {
                if (queue.isEmpty()) speaking(false)
                while (queue.isEmpty()) lock.wait()
                g = gen
                queue.removeFirst().also { newer = queue.size }
            }
            val waited = (SystemClock.elapsedRealtime() - item.at) / 1000.0
            val (skip, speed) = plan(waited, newer)
            if (skip) { Trace.event("mac_voice_skip", "id" to item.id, "waited_s" to waited, "newer" to newer); continue }
            if (item.inCall && !RuVoice.inCall(audio.mode)) {
                Trace.event("mac_voice_skip", "id" to item.id, "why" to "no call", "mode" to audio.mode); continue
            }
            speaking(item.inCall)
            Trace.event("mac_voice_say", "id" to item.id, "waited_s" to waited, "speed" to speed, "newer" to newer,
                "secs" to item.pcm.size / 2.0 / item.rate, "in_call" to item.inCall)
            try { read(item, speed, g) } catch (e: Throwable) { Trace.error("mac_voice", e) }
        }
    }

    /** Plays one phrase to its end, or until [stop] or the end of the call. */
    private fun read(item: Item, speed: Float, g: Int) {
        val track = AudioTrack.Builder()
            .setAudioAttributes(RuVoice.attributes(item.inCall))
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(item.rate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(item.pcm.size).build()
        try {
            track.write(item.pcm, 0, item.pcm.size)
            track.setVolume(volume)
            if (speed != 1f) runCatching { track.playbackParams = PlaybackParams().setSpeed(speed).setPitch(1f) }
                .onFailure { Trace.event("mac_voice_speed", "error" to it.toString()) }
            track.play()
            val frames = item.pcm.size / 2
            // a track that never moves (no output) must not hold the queue
            val limit = SystemClock.elapsedRealtime() + (frames * 1000L / item.rate / speed).toLong() + STUCK_MS
            var ticks = 0
            while (track.playbackHeadPosition < frames) {
                if (g != gen) return
                if (item.inCall && ++ticks % 10 == 0 && !RuVoice.inCall(audio.mode)) {
                    Trace.event("mac_voice_hangup", "mode" to audio.mode); return
                }
                if (SystemClock.elapsedRealtime() > limit) { Trace.event("mac_voice_stuck", "id" to item.id); return }
                Thread.sleep(10)
            }
        } finally {
            runCatching { track.pause(); track.flush() }
            track.release()
        }
    }

    companion object {
        /** A phrase that waited this long is read at [MAX_RATE], one that waited less in proportion. */
        const val FULL_S = 1.0
        const val MAX_RATE = 1.3f
        private const val STUCK_MS = 1500L

        /** Whether to skip a phrase that waited `waited` s with `newer` behind it, and the speed to read it at. */
        fun plan(waited: Double, newer: Int): Pair<Boolean, Float> {
            if (waited >= RuVoice.SKIP_S && newer > 0) return true to 1f
            val k = (waited / FULL_S).coerceIn(0.0, 1.0)
            return false to (1f + (MAX_RATE - 1f) * k.toFloat())
        }

        /** The Mac reads this translation, so its voice is waited for (a server before 20.12 does not read a «[…» one). */
        fun expected(ru: String) = !ru.startsWith("[") && RuVoice.spoken(ru) != null

        /** A phrase's voice that has not come this long after its text is taken for lost (Silero's median is 0.2 s). */
        const val LOST_MS = 6000L
    }
}
