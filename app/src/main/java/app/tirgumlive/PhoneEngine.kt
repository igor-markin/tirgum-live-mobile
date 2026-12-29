package app.tirgumlive

import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import app.tirgumlive.live.AppendLive
import app.tirgumlive.live.Card
import app.tirgumlive.live.ClauseMt
import app.tirgumlive.live.Doubt
import app.tirgumlive.live.EnergyPause
import app.tirgumlive.live.Genders
import app.tirgumlive.live.Heard
import app.tirgumlive.live.KeyCut
import app.tirgumlive.live.Lexicon
import app.tirgumlive.live.LiveSettings
import app.tirgumlive.live.LiveText
import app.tirgumlive.live.Loudness
import app.tirgumlive.live.MadeUp
import app.tirgumlive.live.MenuWords
import app.tirgumlive.live.NotHebrew
import app.tirgumlive.live.Other
import app.tirgumlive.live.RawModel
import app.tirgumlive.live.RudeGuard
import app.tirgumlive.live.SharedTerms
import app.tirgumlive.live.Tail
import app.tirgumlive.live.Terms
import app.tirgumlive.live.Vocabulary
import app.tirgumlive.live.Voice
import app.tirgumlive.live.VoicePitch
import app.tirgumlive.live.Word
import com.k2fsa.sherpa.onnx.EndpointConfig
import com.k2fsa.sherpa.onnx.EndpointRule
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig

/**
 * The models of the phone mode (0.55.0, T-790), loaded once and kept while the mode is on: the Hebrew recognizer
 * (sherpa-onnx zipformer2 int8, ivrit.ai, in the APK) and the translator (Bergamot, downloaded: [ModelStore]). Both on the CPU.
 */
class PhoneModels private constructor(val recognizer: OnlineRecognizer, /** For [Ahead]; null on a phone with little memory. */ val quick: OnlineRecognizer?, /** Is it a voice: for [MadeUp]. */ val vad: Vad, val translator: BergamotEngine, val lexicon: Lexicon) {
    /** The recognizer on trial ([LiveSettings.tinyEar]), loaded when it is first chosen. */
    @Volatile var tiny: TinyAsr? = null; private set

    private fun chosen(context: Context) = also {
        if (BuildConfig.TINYASR && LiveSettings.tinyEar && tiny == null) runCatching {
            val t0 = SystemClock.elapsedRealtime()
            tiny = TinyAsr.load(context)
            Trace.event("tinyasr", "ms" to SystemClock.elapsedRealtime() - t0)
        }.onFailure { Trace.error("tinyasr", it) }   // the usual recognizer listens then
    }

    /** One pass through both, so the first phrases of a call do not wait for memory to be read in. */
    private fun warmUp() {
        for (r in listOfNotNull(recognizer, quick)) {
            val s = r.createStream("")
            s.acceptWaveform(FloatArray(AudioInput.RATE * 3), AudioInput.RATE)
            while (r.isReady(s)) r.decode(s)
            s.release()
        }
        translator.translateText("שלום, מה שלומך היום?", "he", "ru")
    }

    private fun release() {
        recognizer.release()
        quick?.release()
        vad.release()
        tiny?.release()
        translator.close()
    }

    companion object {
        private var loaded: PhoneModels? = null
        /** Seconds: longer than any call. */
        private const val NO_BOUND = 1e6f
        /** The second recognizer takes about 0.1 GB: phones sold as 6 GB and more. */
        private const val QUICK_RAM = 5_000_000_000L
        private fun ram(context: Context) = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem
        /** Why the last load failed; "" when it did not. */
        @Volatile var error = ""; private set

        val isLoaded: Boolean get() = loaded != null

        /** Loads the models unless they are loaded. Null when the translator is not downloaded or a load failed ([error]). */
        @Synchronized
        fun get(context: Context): PhoneModels? {
            loaded?.let { return it.chosen(context) }
            val store = ModelStore(context)
            if (LangPacks.LIVE.any { !store.isReady(it) }) { error = tr(R.string.no_pack); return null }
            val t0 = SystemClock.elapsedRealtime()
            return runCatching {
                val assets = context.assets
                fun text(path: String) = runCatching { assets.open(path).bufferedReader().use { it.readText() } }.getOrNull()
                text("vocabulary.json")?.let { Terms.vocabulary = Vocabulary.parse(it).withBuiltIn() }
                text("tirgum-core/terms.tsv")?.let { SharedTerms.load(it, text("terms-app.tsv").orEmpty()) }
                PhoneModels(OnlineRecognizer(assets, config("encoder", 2)), if (ram(context) >= QUICK_RAM) OnlineRecognizer(assets, config("encoder-chunk32", 1)) else null,
                    Vad(assets, VadModelConfig(sileroVadModelConfig = SileroVadModelConfig(model = "asr/silero_vad.onnx", windowSize = Voice.WINDOW), sampleRate = AudioInput.RATE, numThreads = 1)),
                    BergamotEngine(store), text("lex/he.txt")?.let { Lexicon.parse(it) } ?: Lexicon.EMPTY).also { it.warmUp(); it.chosen(context) }
            }.onSuccess {
                loaded = it; error = ""
                SessionStats.loads["speech"] = SystemClock.elapsedRealtime() - t0
                Trace.event("phone_models", "ms" to SystemClock.elapsedRealtime() - t0, "terms" to SharedTerms.isLoaded(),
                    "vocabulary" to Terms.vocabulary.entries.size)
            }.onFailure {
                error = tr(R.string.models_failed, it.message.orEmpty())
                Trace.error("phone_models", it)
            }.getOrNull()
        }

        /** Frees the memory unless a session needs them ([free] is asked under the lock a session's [get] waits for). */
        @Synchronized
        fun unload(free: () -> Boolean = { true }) {
            if (loaded == null || !free()) return
            loaded?.release()
            loaded = null
            Trace.event("phone_models", "unloaded" to true)
        }

        private fun config(encoder: String, threads: Int) = OnlineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = AudioInput.RATE, featureDim = 80, dither = 0f),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig("asr/$encoder.int8.onnx", "asr/decoder.int8.onnx", "asr/joiner.int8.onnx"),
                tokens = "asr/tokens.txt", numThreads = threads, modelType = "zipformer2", provider = "cpu",
            ),
            // The phrase ends by [EnergyPause]. No bound on a stream's length: the model is streaming and needs none, and the
            // bound of 30 s cut a menu that never pauses in the middle of a word (a call: «press star 3» lost its 3)
            endpointConfig = EndpointConfig(EndpointRule(false, 1000f, 0f), EndpointRule(true, 3f, 0f), EndpointRule(false, 0f, NO_BOUND)),
            enableEndpoint = true, decodingMethod = "modified_beam_search", maxActivePaths = 4,
        )
    }
}

/**
 * One session heard and translated on the phone, without the Mac: the server's phrases.py without Whisper.
 * Audio → zipformer → [AppendLive] (phrases, drafts) → Bergamot he→en→ru. [audio] and [close] come from one thread;
 * [out] is called from that thread, the translator's and the final pass's. While [exact], a settled phrase stays a draft until
 * [Finals] has its last text.
 */
class PhoneEngine(private val models: PhoneModels, private val call: Boolean, private val exact: () -> Boolean = { false },
                  /** Somebody looks at the open phrase, and the phone is cool enough for the draft ahead ([Ahead]). */
                  private val watched: () -> Boolean = { true },
                  private val out: Out) {
    /** The same events the Mac sends ([MacLink]). */
    interface Out {
        fun partial(he: String, ru: String)
        fun draft(id: Int, he: String, ru: String, doubt: Doubt)
        fun settled(id: Int)
        /** `latencyS`: from the end of the phrase's speech to this translation. */
        fun final(id: Int, he: String, ru: String, latencyS: Double, doubt: Doubt)
        /** A phrase said in Russian or English, in place of [final]. */
        fun other(id: Int, said: Other, latencyS: Double) = final(id, said.text, said.ru, latencyS, Doubt.NONE)
        fun gender(g: String, why: String)
        /** How the final pass of a phrase ended ([Finals]): "" is taken, else why the draft stayed. */
        fun exact(why: String) {}
    }

    /** The other side's gender: as the owner set it ("f", "m"), or "" and then as [heard]. */
    @Volatile var chosen = ""
    @Volatile private var heard = ""
    /** A change of gender said by one phrase's pitch: taken when the next one says it too. */
    private var doubt = ""

    private val pause = EnergyPause(if (call) CALL_PAUSE else LiveSettings.meetingPause)
    private val key = KeyCut()
    @Volatile private var keyed = false
    private val tiny = models.tiny?.takeIf { LiveSettings.tinyEar }
    private val ear: Ear = tiny?.ear(menus = call) ?: ZipEar(models.recognizer)
    init { Trace.event("phone_ear", "name" to if (tiny != null) "tinyasr" else "zipformer") }
    private var streamStart = 0.0
    private var samples = 0L
    private val audioS get() = samples.toDouble() / AudioInput.RATE
    private val recent = Recent(AudioInput.RATE * 30)
    private val loudness = Loudness()
    private val voice = models.vad.let { vad -> synchronized(vad) { vad.reset() }; Voice { synchronized(vad) { vad.compute(it) } } }
    private var last = "" to ""
    private var seenTo = 0.0
    private var readTo = 0.0
    private val drafted = HashSet<Int>()
    private val done = HashSet<Int>()

    private val model = object : RawModel {
        private var info: Map<String, Any?> = emptyMap()
        override fun chunk(text: String, forced: String, close: Boolean, upto: Int?, from: String, to: String): String? {
            // a session that has just ended may still be in its last call
            synchronized(models.translator) {
                return models.translator.chunk(text, forced, close, upto, from, to).also { info = mapOf("gen_ms" to models.translator.lastStats.genMs) }
            }
        }
        override fun lastCallInfo() = info
    }

    private val mt = ClauseMt(model) { f -> trace(f["ev"] as String, f - "ev") }
    /** The end of each phrase that waits for its final text, by the audio clock. */
    private val waiting = java.util.concurrent.ConcurrentHashMap<Int, Triple<String, Double, Doubt>>()
    private val finals = Finals(GemmaMt, polish = { he, ru -> mt.polish(he, ru) }, trace = { f -> trace(f["ev"] as String, f - "ev"); out.exact(f["why"] as String) }) { id, ru ->
        waiting.remove(id)?.let { (he, end, doubt) -> final(id, he, ru, end, doubt) }
    }

    private val live: AppendLive = AppendLive(
        mt.also { mt ->
            mt.genders = { if (call) Genders(chosen.ifEmpty { heard }.ifEmpty { null }, LiveSettings.me, oneToOne = true) else Genders() }
            mt.onSpeaker = { g -> if (call && chosen.isEmpty() && g != heard) guess(g, "text") }
        },
        object : AppendLive.Listener {
            override fun onCard(card: Card) = show(card)
            override fun trace(event: String, fields: Map<String, Any?>) = this@PhoneEngine.trace(event, fields)
            override fun onPartial(text: String?) = open()
        },
        join = if (call) AppendLive.CALL_JOIN else AppendLive.MEETING_JOIN, hold = AppendLive.JOIN_HOLD,
    ).also {
        it.hebrewScore = models.lexicon::hebrew
        // tinyasr does not say how sure it is of a word: the sound itself is asked
        if (tiny != null) it.foreign = { a, b -> tiny.foreign(recent.cut(a, b)) }
        if (tiny != null) it.other = ::other
        it.pending = { !ear.open.isNullOrEmpty() }
    }

    /** The draft's own genders: what it misheard says nothing of the speaker. */
    private val quickMt = ClauseMt(model) {}.also { it.genders = { mt.genders() } }
    private val ahead: Ahead? = if (tiny != null) Ahead(null, ::quickRussian, ::open) else models.quick?.let { Ahead(it, ::quickRussian, ::open) }

    /** The sound between two seconds, heard as Russian or English. From the translator's thread. */
    private fun other(from: Double, to: Double): Other? {
        val (lang, text) = tiny?.other(recent.cut(from, to + .3)) ?: return null
        if (!LiveText.hasWords(text)) return null
        val ru = synchronized(models.translator) { models.translator.translateText(text, lang, "ru") } ?: return null
        return Other(lang, text, ru)
    }

    private fun quickRussian(he: String): String? {
        val card = Card(0, 0.0)
        he.split(' ').forEach { card.words += Word(it, 0.0) }
        val text = card.hebrew()
        val ru = synchronized(models.translator) { models.translator.translateText(text, "he", "ru") } ?: return null
        return quickMt.polish(text, RudeGuard.clean(text, ru).first)
    }

    private fun trace(event: String, fields: Map<String, Any?>) {
        SessionStats.event(event, fields)
        // the owner's own build tunes on the words; everybody else's journal has none
        Trace.event("phone_$event", *(if (BuildConfig.MAC_MODE) fields else Trace.words(fields)).plus("audio_s" to audioS).toList().toTypedArray())
    }

    /** What listens, for the text of a talk in a trial build ([note]). */
    val about = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}), " + (if (tiny == null) "zipformer" else if (call) "tinyasr, menu hints" else "tinyasr") +
        (if (MenuWords.enabled) "" else ", menu rules off")
    private val notes = java.util.concurrent.ConcurrentHashMap<Int, String>()

    /** How phrase [id] came to be: seconds from its end to its text, why it ended, and what the translator was given where that is not what is shown. */
    fun note(id: Int): String = notes[id].orEmpty()

    private fun note(c: Card) {
        if (!BuildConfig.TINYASR) return
        val given = c.hebrew()
        notes[c.id] = String.format(java.util.Locale.US, "%.1f s", (live.audioNow() - c.span().second).coerceAtLeast(0.0)) + " · " + c.reason +
            (if (c.notHebrew) " · not Hebrew: " + c.hebrewText() else if (given != c.hebrewText()) " · → $given" else "")
    }

    private fun final(id: Int, he: String, ru: String, end: Double, doubt: Doubt) {
        val s = (live.audioNow() - end).coerceAtLeast(0.0)
        SessionStats.time(SessionStats.Stage.FINAL, s * 1000)
        out.final(id, he, ru, s, doubt)
    }

    /** The user pressed a button of the call's menu. Any thread. */
    fun pressed() { keyed = true }

    /** 100 ms of 16 kHz mono audio. */
    fun audio(x: FloatArray) {
        ahead?.audio(x, audioS, watched())
        samples += x.size
        recent.add(x)
        loudness.add(x)
        voice.add(x)
        live.setClock(audioS)
        var decoded = ear.audio(x)
        val silent = pause.step(x) || ear.ended
        val pressed = keyed.also { if (it) keyed = false }
        val cut = key.step(x, pressed)
        val end = silent || cut
        if (end) {
            // what the model still holds is decoded now, whatever ended the stream
            decoded = ear.flush() || decoded
        }
        collect(decoded, end, if (cut) "key" else if (silent) "silence" else null)
        // nothing was being said: a phrase that waits for its next words waits no more
        if (pressed && !key.waits && !cut) live.release("key")
        if (end) {
            ear.restart()
            streamStart = audioS
            live.streamReset()
            pause.reset()
            key.reset()
            ahead?.pause(audioS)
        }
        live.tick()
    }

    private fun collect(decoded: Boolean, final: Boolean, reason: String?) {
        val r = ear.said()
        ear.open?.let { o -> ahead?.heard(o.map { Heard(it.text, streamStart + it.end) }) }
        live.collect(r.tokens, r.times, streamStart, decoded, final, reason, pause = reason == "silence", logProbs = r.logProbs)
        open()
    }

    /** «Быстрый» was chosen: the phrases that wait for the slow model get the text they have, now. */
    fun fast() = finals.giveUp()

    @Volatile private var ending = false

    /**
     * The session ends: the phrase still open is closed as heard and gets its text, and those that wait for the slow model
     * keep the text they have. From the thread of [audio], after the last of it; [close] comes next.
     */
    fun finish() {
        ending = true
        ahead?.close()
        finals.giveUp()
        collect(ear.flush(), true, "end")
        live.finish("end", FINISH_MS)
    }

    /** Frees the session's own memory; what is still open is dropped ([finish] first keeps it). */
    fun close() {
        ahead?.close()
        finals.close()
        live.shutdown()
        ear.close()
    }

    /** The open phrase as heard, with what [ahead] has heard past it, and its draft. */
    private fun open() {
        val o = live.opened()
        var he = o.he
        var ru = o.ru
        var ends = o.ends
        val quick = ahead?.takeIf { it.on }
        if (quick != null) {
            val tail = if (tiny != null) quick.words else Tail.after(o.last, quick.words, audioS)
            he = (listOf(he) + tail.map { it.text }).filter { it.isNotBlank() }.joinToString(" ")
            ends = ends + tail.map { it.end }
            if (he.isNotBlank() && ru != NotHebrew.TEXT) {
                quick.want(o.id, he)
                // until the new words are translated, the longer of the two texts of this phrase: the shown one does not shrink
                quick.draft?.takeIf { it.id == o.id && (it.he == he || it.ru.length > ru.length) }?.let { ru = it.ru }
            }
        }
        seen(ends, translated = quick != null && quick.draft?.he == he)
        var now = he to ru
        // thanks from a quiet room are not even shown for a moment: the recognizer is up to 3 s behind the sound
        if (MadeUp.onlyThanks(now.first) && MadeUp.thanks(now.first, loudness.of(audioS - 3, audioS), voice = voice.seconds(audioS - 3, audioS))) now = "" to ""
        if (now == last) return
        last = now
        out.partial(now.first, now.second)
    }

    /** The words that end at [ends] are on the screen: how long that took. */
    @Synchronized private fun seen(ends: List<Double>, translated: Boolean) {
        val now = live.audioNow()
        for (e in ends) if (e > seenTo) { seenTo = e; SessionStats.time(SessionStats.Stage.SEEN, (now - e) * 1000) }
        if (translated) for (e in ends) if (e > readTo) { readTo = e; SessionStats.time(SessionStats.Stage.READ, (now - e) * 1000) }
    }

    private fun show(c: Card) {
        if (!c.closed) return open()
        seen(c.words.map { it.end }, translated = true)
        val he = c.hebrewText()
        if (!c.notHebrew && MadeUp.onlyThanks(he)) {
            val (a, b) = c.span()
            val sound = loudness.of(a, b + .3)
            val spoken = voice.seconds(a, b + .3)
            val drop = MadeUp.thanks(he, sound, c.logProb(), spoken)
            if (c.id !in done && (c.settled || drop)) trace("thanks", mapOf("card" to c.id, "he" to he, "dropped" to drop, "over_db" to sound?.over, "voiced_s" to sound?.voiced, "speech_s" to spoken,
                "log_prob" to c.logProb(), "from" to a, "to" to b))
            if (drop) {
                if (done.add(c.id)) out.settled(c.id)
                return open()
            }
        }
        if (!c.settled) {
            if (drafted.add(c.id)) pitch(c)
            out.draft(c.id, he, c.russianText(), c.doubt())
            open()
        } else if (done.add(c.id)) {
            note(c)
            if (c.id !in drafted) pitch(c)
            c.doubt().let { d -> trace("doubt", mapOf("card" to c.id, "phrase" to d.phrase, "words" to d.words.size, "of" to c.words.size, "log_prob" to c.logProb())) }
            val said = c.other
            if (said != null) {
                val s = (live.audioNow() - c.span().second).coerceAtLeast(0.0)
                SessionStats.time(SessionStats.Stage.FINAL, s * 1000)
                out.other(c.id, said, s)
            } else if (!LiveText.hasWords(he)) out.settled(c.id)
            else if (!c.notHebrew && exact() && !ending) {
                out.draft(c.id, he, c.russianText(), c.doubt())
                waiting[c.id] = Triple(he, c.span().second, c.doubt())
                SessionStats.queue(waiting.size)
                finals.submit(c.id, he, c.russianText())
            } else final(c.id, he, c.russianText(), c.span().second, c.doubt())
            open()
        }
    }

    /** The first guess by the voice is taken at once, a change only when two phrases in a row say so (the server's _voice). */
    private fun pitch(c: Card) {
        if (!call || chosen.isNotEmpty() || c.notHebrew) return
        val (a, b) = c.span()
        val hz = VoicePitch.hz(recent.cut(a, b + .3))
        val g = VoicePitch.gender(hz)
        trace("pitch", mapOf("card" to c.id, "hz" to hz, "gender" to g))
        when {
            g == null -> {}
            g == heard -> doubt = ""
            heard.isEmpty() || doubt == g -> guess(g, "voice")
            else -> doubt = g
        }
    }

    private fun guess(g: String, why: String) {
        heard = g
        doubt = ""
        out.gender(g, why)
    }

    /** The last seconds of audio, by their place on the audio clock. */
    private class Recent(private val size: Int) {
        private val ring = FloatArray(size)
        private var total = 0L
        @Synchronized fun add(x: FloatArray) { for (v in x) ring[(total++ % size).toInt()] = v }
        @Synchronized fun cut(from: Double, to: Double): FloatArray {
            val b = (to * AudioInput.RATE).toLong().coerceAtMost(total)
            val a = (from * AudioInput.RATE).toLong().coerceAtLeast(maxOf(0L, total - size))
            return if (b <= a) FloatArray(0) else FloatArray((b - a).toInt()) { ring[((a + it) % size).toInt()] }
        }
    }

    companion object {
        /**
         * Seconds of quiet that end a phrase. A call: 1 s, measured on four calls (the translation comes about
         * 1.5 s sooner than with 3 s, 6 torn phrases instead of 4). A meeting has [LiveSettings.meetingPause].
         */
        const val CALL_PAUSE = 1.0
        /** Longer than the translation of a last phrase takes; the history waits for it. */
        const val FINISH_MS = 2000L
    }
}
