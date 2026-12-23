package app.tirgumlive

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build

/**
 * While the Russian voice is on in a call, the other side is hardly heard and the voice is heard well, on the loudspeaker and in the
 * earpiece alike. The voice (accessibility speech) has the level of the media volume: on 23.12 that was 5 of 15 on the loudspeaker under a
 * call at 8 of 15, and the voice was drowned.
 *
 * Android keeps a level for each output. What was changed is written down before it is changed ([Store]) and given back for the output it
 * was changed on: when the voice goes off, before the loudspeaker is switched, at the call's end, or, after a crash, the next time that output is used.
 */
class CallLevels(private val phone: Phone, private val store: Store) {
    /** The phone's volumes; [call] and [media] are of the output in use now. */
    interface Phone {
        /** Where the call, the voice and media are heard now (an AudioDeviceInfo type). */
        val callOn: Int
        val voiceOn: Int
        val mediaOn: Int
        var call: Int
        val callMin: Int
        var media: Int
        val mediaMax: Int
        /** The voice's own level, 0–1. */
        val voice: Float
    }
    interface Store {
        operator fun get(key: String): Int?
        operator fun set(key: String, was: Int?)
        val isEmpty: Boolean
    }

    /** Sets the levels for the voice [on] or off; called every second too, for an output that changed without a word (a headset). */
    @Synchronized fun set(on: Boolean) {
        if (!on && store.isEmpty) return
        val before = "${phone.call} ${phone.media}"
        val call = "call_${phone.callOn}"
        if (on) {
            // once for each output: a level the user sets by hand after that stays
            if (store[call] == null && phone.call > phone.callMin) { store[call] = phone.call; phone.call = phone.callMin }
        } else store[call]?.let { was -> if (phone.call < was) phone.call = was; store[call] = null }

        val media = "media_${phone.mediaOn}"
        val want = Math.round(phone.mediaMax * VOICE)
        // the media volume is the voice's only while both are heard from the same output
        if (on && phone.voiceOn == phone.mediaOn) {
            if (store[media] == null && phone.media < want) { store[media] = phone.media; phone.media = want }
        } else store[media]?.let { was -> phone.media = was; store[media] = null }

        val after = "${phone.call} ${phone.media}"
        if (after != before) Trace.event("call_levels", "voice" to on, "call_on" to phone.callOn, "voice_on" to phone.voiceOn, "media_on" to phone.mediaOn,
            "call_media" to "$before -> $after", "voice_level" to phone.voice)
    }

    companion object {
        /** The voice's level, a part of the loudest. */
        const val VOICE = .8f

        fun of(context: Context): CallLevels {
            val audio = context.getSystemService(AudioManager::class.java)
            val kept = context.getSharedPreferences("call_levels", Context.MODE_PRIVATE)
            return CallLevels(object : Phone {
                private fun on(usage: Int) = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) (if (CallWatch.speaker) 2 else 1)
                    else audio.getAudioDevicesForAttributes(AudioAttributes.Builder().setUsage(usage).build()).firstOrNull()?.type ?: 0
                override val callOn get() = on(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                override val voiceOn get() = on(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                override val mediaOn get() = on(AudioAttributes.USAGE_MEDIA)
                override var call: Int
                    get() = audio.getStreamVolume(AudioManager.STREAM_VOICE_CALL)
                    set(v) = audio.setStreamVolume(AudioManager.STREAM_VOICE_CALL, v, 0)
                override val callMin get() = audio.getStreamMinVolume(AudioManager.STREAM_VOICE_CALL).coerceAtLeast(1)
                override var media: Int
                    get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                    set(v) = audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
                override val mediaMax get() = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                override val voice get() = audio.getStreamVolume(AudioManager.STREAM_ACCESSIBILITY).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_ACCESSIBILITY)
            }, object : Store {
                override val isEmpty get() = kept.all.isEmpty()
                override fun get(key: String) = if (kept.contains(key)) kept.getInt(key, 0) else null
                // written before the level changes: a crash in between must not lose it
                @android.annotation.SuppressLint("ApplySharedPref")
                override fun set(key: String, was: Int?) { kept.edit().run { if (was == null) remove(key) else putInt(key, was) }.commit() }
            })
        }
    }
}
