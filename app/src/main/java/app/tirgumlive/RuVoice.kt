package app.tirgumlive

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import app.tirgumlive.live.VoicePitch
import java.io.File
import java.util.concurrent.Executors

/**
 * The other side's translation read aloud in Russian. The phone's own voices, as in 0.22–0.31 (removed in
 * 0.32.0): offline only, a female and a male one chosen in the settings; the other side's gender picks which.
 *
 * In a call the speech plays as voice communication, so it goes where the call is heard (the earpiece or a headset)
 * and not into the call itself; on the loudspeaker the other side may hear it through the microphone.
 *
 * Speed (measured on a call: the voice read 11 characters a second and fell 17.7 s behind by the 10th phrase): the
 * phrases wait in our own queue; each is read at the chosen rate, faster when it waited [CATCH_S], and skipped when it
 * waited [SKIP_S] and a newer one is waiting. In a call it plays as accessibility speech (0.53.1): a stream of its own, not the call's volume.
 */
class RuVoice(private val context: Context) {
    @Volatile private var tts: TextToSpeech? = null
    @Volatile var ready = false
        private set
    /** The phrases said in this session (a final may come twice: after a reconnect). */
    private val said = HashSet<Int>()
    /** Rate and volume: from the settings. */
    @Volatile var mix = Mix()
    private class Item(val id: Int, val text: String, val voice: String?, val inCall: Boolean, val at: Long)
    private val queue = ArrayDeque<Item>()
    /**
     * Phrases handed to the engine and not yet read. Up to [AHEAD]: the next phrase waits inside the engine while this
     * one is read, so it follows with no gap (0.53.6; before it a call had 0.31 s between a phrase's end and the next one's start).
     */
    private var inEngine = 0
    private val audio = context.getSystemService(AudioManager::class.java)
    /**
     * The call ended: silence at once. On 16.12 (15:11) the call was dropped and a phrase that came 3.7 s later was
     * read on the loudspeaker, because the session ends only when Android's audio mode leaves the call.
     */
    private val onMode = AudioManager.OnModeChangedListener { mode ->
        if (!inCall(mode) && synchronized(queue) { inEngine > 0 || queue.isNotEmpty() } && speakingInCall) {
            Trace.event("ru_voice_hangup", "mode" to mode); stop()
        }
    }
    @Volatile private var speakingInCall = false
    /** Started anew once in this session, after it refused a phrase; the phrases wait meanwhile. */
    private var restarted = false
    @Volatile private var restarting = false
    /** The engine refuses phrases and a new start did not help (any thread). */
    @Volatile var lost: () -> Unit = {}
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    /** Telecom said the call is gone; until the next session nothing more is read to it. */
    @Volatile private var callGone = false

    /** The phone call was removed (CallWatch): stop now and read nothing more of this session. */
    fun hangUp() {
        if (callGone) return
        callGone = true
        Trace.event("ru_voice_hangup", "by" to "telecom")
        stop()
    }
    fun start(done: () -> Unit = {}) {
        if (tts != null) { done(); return }
        runCatching { audio.addOnModeChangedListener(context.mainExecutor, onMode) }
        tts = TextToSpeech(context) { status ->
            ready = status == TextToSpeech.SUCCESS
            Trace.event("ru_voice_start", "ok" to ready, "engine" to tts?.defaultEngine, "voices" to choices())
            voices = local()
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String) = Trace.event("ru_voice_say", "id" to id, "how" to "start")
                override fun onDone(id: String) {
                    if (id == SEX) worker.execute { measured() }
                    Trace.event("ru_voice_say", "id" to id, "how" to "done")
                    ended(id)
                }
                @Deprecated("old API") override fun onError(id: String) { Trace.event("ru_voice_say", "id" to id, "how" to "error"); unmeasured(id); ended(id) }
                override fun onError(id: String, code: Int) { Trace.event("ru_voice_say", "id" to id, "how" to "error $code"); unmeasured(id); ended(id) }
                override fun onStop(id: String, interrupted: Boolean) { Trace.event("ru_voice_say", "id" to id, "how" to "stop"); ended(id) }
            })
            done()
            if (ready) worker.execute { learn() }
            if (restarting) {
                restarting = false
                if (ready) synchronized(queue) { next() } else gaveUp()
            }
        }
    }

    /** The engine did not take a phrase: its service died or hangs. Once a session it is started anew. Holds [queue]. */
    private fun refused(id: Int, code: Int) {
        Trace.event("ru_voice_refused", "id" to id, "code" to code, "again" to !restarted)
        if (restarted) return gaveUp()
        restarted = true
        restarting = true
        ready = false
        main.post {
            synchronized(queue) { inEngine = 0; lastVoice = null; lastInCall = null; warmed = null; measuring = null }
            runCatching { tts?.shutdown() }
            tts = null
            start()
        }
    }

    private fun gaveUp() {
        synchronized(queue) { queue.clear(); inEngine = 0 }
        Trace.event("ru_voice_refused", "gave_up" to true)
        lost()
    }

    /** The phone's Russian voices that need no network, by name («ru-ru-x-ruf-local» and the like). */
    fun choices(): List<String> { voices = local(); return voices.map { it.name } }
    private fun local(): List<Voice> = runCatching {
        tts?.voices.orEmpty().filter { it.locale.language == "ru" && !it.isNetworkConnectionRequired }.sortedBy { it.name }
    }.getOrDefault(emptyList())
    /** Asking the engine takes 0.1–0.2 s: a phrase of a call does not wait for that. */
    @Volatile private var voices: List<Voice> = emptyList()

    // ---------- ready before the first phrase ----------

    private val worker = Executors.newSingleThreadExecutor { Thread(it, "ru-voice").apply { isDaemon = true } }
    private val sexes = context.getSharedPreferences("ru_voices", Context.MODE_PRIVATE)
    private val sample = File(context.cacheDir, "ru-voice.wav")
    private val warmth = File(context.cacheDir, "ru-voice-warm.wav")
    @Volatile private var measuring: String? = null
    /** The voice set in the engine; asking the engine itself is slow. */
    private var lastVoice: String? = null

    /**
     * Which of the voices is a man's: the engine does not say, and its names do not either (23.12: the last one of the list was taken for a
     * man's, and a woman's voice read a man). A sentence is made with a voice, not played, and its pitch is measured, once for each voice, until there is one of each.
     */
    private fun learn() {
        if (measuring != null || !ready || inCall(audio.mode)) return      // a call's own phrases go first
        val names = voices.map { it.name }
        val name = listOf("f", "m").firstNotNullOfOrNull { sex ->
            if (names.any { sexes.getString(it, null) == sex }) null else order(names, sex).firstOrNull { !sexes.contains(it) }
        } ?: return
        measuring = name
        if (!make(name, SAMPLE, sample, SEX)) measuring = null
    }

    /** The engine failed: tried again after the next session, not in a loop. */
    private fun unmeasured(id: String) { if (id == SEX) measuring = null }

    private fun measured() {
        val name = measuring ?: return
        val hz = runCatching { VoicePitch.hz(wav16k(sample.readBytes())) }.getOrNull()
        sample.delete()
        val sex = VoicePitch.gender(hz) ?: "?"
        Trace.event("ru_voice_sex", "voice" to name, "hz" to hz, "sex" to sex)
        sexes.edit().putString(name, sex).apply()
        measuring = null
        learn()
    }

    /** Makes speech into a file: the engine loads the voice, and nothing is heard. */
    private fun make(voice: String?, text: String, to: File, id: String): Boolean = synchronized(queue) {
        val t = tts ?: return false
        use(t, voice)
        runCatching { t.synthesizeToFile(text, Bundle(), to, id) }.getOrNull() == TextToSpeech.SUCCESS
    }
    private fun use(t: TextToSpeech, voice: String?) {
        if (voice == null || voice == lastVoice) return
        voices.firstOrNull { it.name == voice }?.let { t.voice = it; lastVoice = voice }
    }

    /** Loads [voice] ahead: cold, the first phrase of a call waited 1.9 s for it, the next ones 0.15 s (23.12). [again]: also when it was loaded before. */
    fun warm(voice: String?, again: Boolean = false) {
        if (!ready || voice == null || voice == warmed && !again) return
        warmed = voice
        worker.execute { make(voice, "Да.", warmth, WARM) }
    }
    @Volatile private var warmed: String? = null

    /** The voice for the other side's gender: "f", "m" or "" (unknown: the female voice). A voice chosen in the settings stays as chosen. */
    fun voiceFor(gender: String, female: String, male: String): String? {
        val all = voices.ifEmpty { local().also { voices = it } }.map { it.name }
        if (all.isEmpty()) return null
        val want = if (gender == "m") male else female
        if (want in all) return want
        return pick(all, if (gender == "m") "m" else "f") { sexes.getString(it, null) }
    }

    /** A new session: its phrases may be said again. */
    fun reset() { synchronized(said) { said.clear() }; callGone = false; restarted = false; stop() }

    /**
     * Says the translation of phrase `id` once, after the ones already waiting. `inCall`: to the call's earpiece or
     * headset, not to the loudspeaker as media.
     */
    fun say(id: Int, ru: String, voice: String?, inCall: Boolean) {
        if ((tts == null || !ready) && !restarting) return
        if (inCall && callGone) return
        val text = spoken(ru) ?: return
        synchronized(said) { if (!said.add(id)) return }
        synchronized(queue) {
            queue.addLast(Item(id, text, voice, inCall, SystemClock.elapsedRealtime()))
            next()
        }
    }

    private fun ended(id: String) {
        if (id.startsWith("card-")) synchronized(queue) { inEngine = (inEngine - 1).coerceAtLeast(0); next() }
    }

    /** Reads the next phrase that is still worth reading; the call's volume comes back when none is left. */
    private fun next() {
        if (restarting) return
        val t = tts ?: return
        while (inEngine < AHEAD) {
            val item = queue.removeFirstOrNull() ?: run { return }
            val waited = (SystemClock.elapsedRealtime() - item.at) / 1000.0
            val m = mix
            val (skip, rate) = plan(waited, queue.size, m.rate)
            if (skip) { Trace.event("ru_voice_skip", "id" to item.id, "waited_s" to waited, "newer" to queue.size); continue }
            if (item.inCall && !inCall(audio.mode)) {
                Trace.event("ru_voice_skip", "id" to item.id, "why" to "no call", "mode" to audio.mode); continue
            }
            speakingInCall = item.inCall
            // the voice and the route only when they change: each set costs the engine time
            use(t, item.voice)
            if (lastInCall != item.inCall) { t.setAudioAttributes(attributes(item.inCall)); lastInCall = item.inCall }
            t.setSpeechRate(rate)
            Trace.event("ru_voice_plan", "id" to item.id, "waited_s" to waited, "rate" to rate, "volume" to m.volume, "voice" to item.voice,
                "newer" to queue.size, "to" to devices(item.inCall))
            val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, m.volume) }
            val code = t.speak(item.text, TextToSpeech.QUEUE_ADD, params, "card-${item.id}")
            // counted as being read, a refused phrase would hold its place for ever, and the voice would fall silent
            if (code != TextToSpeech.SUCCESS) { queue.addFirst(item); refused(item.id, code); return }
            inEngine++
        }
    }
    private var lastInCall: Boolean? = null

    /** Where Android sends the voice now (the journal: the earpiece, a headset or the loudspeaker). */
    private fun devices(inCall: Boolean): String = runCatching {
        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            audio.getAudioDevicesForAttributes(attributes(inCall)).joinToString(",") { it.type.toString() } else "?") +
            " · vol ${audio.getStreamVolume(AudioManager.STREAM_ACCESSIBILITY)}/${audio.getStreamMaxVolume(AudioManager.STREAM_ACCESSIBILITY)}"
    }.getOrElse { "? $it" }

    /** Plays a sample in `voice` now (▶ in the settings). */
    fun hear(voice: String?) {
        val t = tts ?: return
        synchronized(queue) { use(t, voice) }
        t.setAudioAttributes(attributes(false)); lastInCall = false
        t.setSpeechRate(mix.rate)
        val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, mix.volume) }
        t.speak(SAMPLE, TextToSpeech.QUEUE_FLUSH, params, "sample")
    }

    fun stop() {
        synchronized(queue) { queue.clear(); inEngine = 0 }
        tts?.stop()
        measuring = null
        worker.execute { learn() }      // what a call kept from being measured
    }

    fun close() { runCatching { audio.removeOnModeChangedListener(onMode) }; tts?.shutdown(); tts = null; ready = false }

    companion object {
        const val SAMPLE = "Здравствуйте. Вас слушают, говорите, пожалуйста."
        /** Phrases in the engine at once: the one read now and the next. */
        const val AHEAD = 2
        private const val OTHER = "[другой язык]"
        private const val SEX = "sex"
        private const val WARM = "warm"

        /** Google's voices that sound best, first; the rest after them. */
        private val FIRST = mapOf("f" to listOf("star02", "ruc", "rue", "dfc"), "m" to listOf("star05", "ruf", "rud"))
        fun order(all: List<String>, sex: String): List<String> =
            FIRST.getValue(sex).mapNotNull { part -> all.firstOrNull { "-$part-" in it } }.let { it + (all - it.toSet()) }

        /** The best voice measured to be of this [sex]; while none is, the likeliest by its name. */
        fun pick(all: List<String>, sex: String, known: (String) -> String?): String? =
            order(all, sex).let { o -> o.firstOrNull { known(it) == sex } ?: o.firstOrNull { known(it) == null } ?: o.firstOrNull() }

        /** 16-bit mono WAV as 16 kHz samples, −1…1. */
        fun wav16k(b: ByteArray): FloatArray {
            val d = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            var at = 12; var rate = 0
            while (at + 8 <= b.size) {
                val name = String(b, at, 4, Charsets.US_ASCII); val size = d.getInt(at + 4)
                if (name == "fmt ") rate = d.getInt(at + 12)
                if (name == "data") {
                    val from = at + 8
                    val n = minOf(size.takeIf { it > 0 } ?: Int.MAX_VALUE, b.size - from) / 2
                    if (rate <= 0 || n == 0) return FloatArray(0)
                    return FloatArray((n * 16000L / rate).toInt()) { i -> d.getShort(from + 2 * (i.toLong() * rate / 16000).toInt()) / 32768f }
                }
                at += 8 + size + size % 2
            }
            return FloatArray(0)
        }

        /** A phone or VoIP call holds the audio: the voice may speak to its earpiece. */
        fun inCall(mode: Int) = mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION ||
            mode == AudioManager.MODE_CALL_REDIRECT || mode == AudioManager.MODE_COMMUNICATION_REDIRECT

        /** A phrase that waited this long is read faster; one that waited [SKIP_S] is dropped if a newer one waits. */
        const val CATCH_S = 4.0
        const val SKIP_S = 10.0
        const val CATCH_UP = 1.35f
        const val MAX_RATE = 2.5f

        /** Whether to skip a phrase that waited `waited` s with `newer` behind it, and the rate to read it at. */
        fun plan(waited: Double, newer: Int, rate: Float): Pair<Boolean, Float> = when {
            waited >= SKIP_S && newer > 0 -> true to rate
            waited >= CATCH_S -> false to (rate * CATCH_UP).coerceAtMost(MAX_RATE)
            else -> false to rate
        }

        /**
         * In a call the voice plays as accessibility speech, with a volume of its own (0.53.1; the call's own sound
         * shared the call's volume and was drowned by the other side), outside a call as media.
         */
        fun attributes(inCall: Boolean): AudioAttributes = AudioAttributes.Builder()
            .setUsage(if (inCall) AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY else AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()

        /** What is read of a translation: without «[другой язык]»; null when nothing is left to say. */
        fun spoken(ru: String): String? {
            val t = ru.replace(OTHER, " ").replace("…", " ").trim().replace(Regex("\\s+"), " ")
            return t.takeIf { s -> s.any { it.isLetterOrDigit() } }
        }
    }
}

/** The voice's settings: rate (1 = the engine's own), volume 0–1. */
data class Mix(val rate: Float = 1.5f, val volume: Float = 1f)
