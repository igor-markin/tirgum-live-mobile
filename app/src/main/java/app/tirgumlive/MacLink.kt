package app.tirgumlive

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.tirgumlive.live.LiveSettings
import app.tirgumlive.live.MicGain
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Tirgum core on the Mac (stage 1): the phone sends the call's or the microphone's audio to the Mac over
 * Tailscale (WebSocket, PCM 16 kHz mono) and shows the Hebrew and the Russian the Mac sends back.
 *
 * Every session of the app goes through here (0.37.0): a call (answered or started with the floating button, or by a press) and the microphone. [Core]
 * owns the session and gives a [Sink]: the Mac's phrases go to the call's screen and its history. The Mac records
 * the call; the phone keeps no sound.
 *
 * The Mac's drafts (0.39.0): `partial` carries the open phrase's Hebrew and its draft Russian; a `card` event of a
 * closed phrase still waiting for its final pass shows as a draft line ([Line.final] false) that its `final` replaces in
 * place. A server that sends only `final` works as before.
 *
 * The other side's gender (0.39.0, the 👩/👨 button): [otherGender] goes to the Mac in every `hello` (so after each
 * reconnect) and in a `gender` frame when it changes; the Mac translates the next phrases with it.
 *
 * The Mac says it is alive once a second; 3 s without a word from it is «Мак недоступен»: audio read meanwhile is
 * thrown away (never queued), and the link tries again every 2 s by itself.
 *
 * The phone mode (0.55.0, T-790): with [onPhone] the same session goes to [PhoneEngine] on the phone instead: the same audio,
 * the same events, nothing is sent to the Mac. The choice is taken when a session starts.
 */
object MacLink {
    enum class Conn { OFF, CONNECTING, ONLINE, OFFLINE, BUSY }
    enum class Source { CALL, MIC }
    /** A phrase from the Mac: `final` false is a draft (closed, its final pass still to come). */
    data class Line(val id: Int, val he: String, val ru: String, val latencyS: Double?, val final: Boolean = true,
                    val doubt: app.tirgumlive.live.Doubt = app.tirgumlive.live.Doubt.NONE)

    /** Who owns the session (the [Core]): told on the main thread, except [audio], on the audio thread. */
    interface Sink {
        /** A phrase from the Mac; the same id again replaces it. */
        fun final(line: Line) {}
        /** A closed phrase's draft (0.39.0); its [final] replaces it. */
        fun draft(line: Line) {}
        /** The draft `id` will not be followed by a final of its own (the Mac took it for noise), unless one comes next. */
        fun settled(id: Int) {}
        /** What is heard now, or null while nothing is open. */
        fun input(label: String?) {}
        /** [trouble] changed. */
        fun trouble() {}
        /** The phrase `id` read in Russian by the Mac: PCM 16-bit mono at `rate` . */
        fun voice(id: Int, pcm: ByteArray, rate: Int) {}
        /** The Mac could not read the phrase `id` (a server since 20.12 says so). */
        fun voiceFailed(id: Int) {}
        /** «Точный» is done with a phrase, on the main thread: "" or why the draft stayed ([Finals]). */
        fun exact(why: String) {}
    }

    var conn by mutableStateOf(Conn.OFF); private set
    /** Why the Mac is not reachable, or the server's refusal; "" when all is well. */
    var detail by mutableStateOf(""); private set
    var rttMs by mutableStateOf<Long?>(null); private set
    var input by mutableStateOf<String?>(null); private set
    /** What is wrong with the session's microphone, or null. */
    var trouble by mutableStateOf<MicTrouble?>(null); private set
    /** The voice is too far from the microphone to be heard well ([PhoneEngine.Out.far]). */
    var far by mutableStateOf(false); internal set
    /** «Скрыть»: the hint does not come back in this session. */
    private var farHidden = false
    fun hideFar() { farHidden = true; far = false }
    /** Why the call has no sound, in words for the user, or null. [detail] is about the translator. */
    var noSound by mutableStateOf<String?>(null); internal set
    var partial by mutableStateOf(""); private set
    /** The draft Russian of the open phrase ([partial]); "" from a server that does not send it. */
    var partialRu by mutableStateOf(""); private set
    /**
     * The other side's gender as the owner set it: "f", "m" or "" (the Mac guesses it from the Hebrew). Every call starts
     * as [NEW_CALL_GENDER], auto since 16.12 (before: a woman, 0.24.6); the owner may set it before the call, on
     * «Перевод на Маке», and [Core] sets it back after the call.
     */
    var otherGender by mutableStateOf(NEW_CALL_GENDER); private set
    /** Every call starts on auto. */
    const val NEW_CALL_GENDER = ""
    /** On auto: the gender the Mac heard last (by the voice's pitch or the Hebrew), "f", "m" or "" (nothing yet). */
    var heardGender by mutableStateOf(""); internal set
    /** The other side's gender the app goes by (the voice for the Russian): as set, else as heard. */
    val gender: String get() = otherGender.ifEmpty { heardGender }
    var running by mutableStateOf(false); private set
    var source by mutableStateOf(Source.MIC); private set
    /** Audio seconds thrown away while the Mac was unreachable, this session. */
    var droppedS by mutableStateOf(0.0); private set
    val lines = mutableStateListOf<Line>()
    /** «На телефоне»: the next session is heard and translated here, not on the Mac. */
    @Volatile var onPhone = false
    /** «Точный»: a phrase of the phone's session gets its last text from [GemmaMt], once that is loaded. */
    @Volatile var exact = false
        set(on) { field = on; if (!on) phone?.fast() }
    /** The session that runs is on the phone. */
    var phoneSession by mutableStateOf(false); private set
    @Volatile private var phone: PhoneEngine? = null
    /** The sound of the call that is translated on the phone. */
    @Volatile private var sound: CallSound? = null

    /** A button went into the call: the phrase it answers is over. */
    fun pressed() { if (phoneSession) phone?.pressed() }

    /**
     * Runs [switch] (the loudspeaker) with the call's sound let go: the switch is much slower while the
     * sound is read, and nothing is heard meanwhile (the journals of 22.12). [switched] opens the sound again.
     */
    fun aside(switch: () -> Unit) {
        val s = sound
        if (s == null) return switch()
        Thread({ s.hold(); main.post(switch) }, "sound-aside").start()
    }
    fun switched() { sound?.resume() }
    /** «Пауза» of a microphone session: the audio is read (and recorded) but not sent. */
    @Volatile var paused = false
    @Volatile private var sink: Sink? = null

    /** 100 ms each: longer than the pause that ends a phrase of a meeting ([LiveSettings.meetingPause]). */
    private const val PAUSE_CHUNKS = 45
    /** The phone's heat is looked at every 5 s. */
    private const val HEAT_BLOCKS = 50
    /** Blocks that wait: more than this and the draft ahead would only slow the phone down. */
    private const val CATCHING_UP = 5
    /** Too warm for the second recognizer ([Ahead]). */
    @Volatile private var hot = false
    private const val SILENT_MS = 3000L
    private const val RETRY_MS = 2000L
    /** The longest the next session waits for the sound of the last one. */
    private const val RELEASE_S = 5L
    private val main = Handler(Looper.getMainLooper())
    private val http = OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS).readTimeout(0, TimeUnit.MILLISECONDS).build()
    private lateinit var appContext: Context
    @Volatile private var ws: WebSocket? = null
    @Volatile private var online = false
    @Volatile private var lastHeard = 0L
    @Volatile private var nextTry = 0L
    @Volatile private var gen = 0

    fun url(context: Context): String =
        context.getSharedPreferences("mac", Context.MODE_PRIVATE).getString("url", null)?.takeIf { it.isNotBlank() }
            ?: BuildConfig.MAC_URL

    fun setUrl(context: Context, url: String) {
        context.getSharedPreferences("mac", Context.MODE_PRIVATE).edit().putString("url", url.trim()).apply()
    }

    private fun ui(block: () -> Unit) = main.post(block)

    /** The session's sound file, when the user asked for one: gets what was heard, before any gain, never a pause. */
    @Volatile private var recorder: Recorder? = null

    fun start(context: Context, src: Source, sink: Sink? = null, recorder: Recorder? = null) {
        if (running) stop()
        MicCheck.stop()
        appContext = context.applicationContext
        val g = ++gen
        this.sink = sink
        this.recorder = recorder
        running = true; source = src; droppedS = 0.0; partial = ""; partialRu = ""; detail = ""; paused = false; lines.clear()
        heardGender = ""; phoneSession = onPhone; trouble = null; noSound = null; far = false; farHidden = false
        Trace.event("mac_start", "source" to src.name, "on" to if (onPhone) "phone" else "mac", "url_set" to url(appContext).isNotBlank())
        val here = onPhone
        val before = released
        val free = CountDownLatch(1).also { released = it }
        Thread({
            // the last session may still be letting its microphone or the call's sound go
            if (!before.await(RELEASE_S, TimeUnit.SECONDS)) Trace.event("mac_start", "last" to "still holds the sound")
            if (g != gen) { free.countDown(); ui { over = g; ending.remove(g)?.done?.invoke() } }
            else if (here) phoneLoop(g, free) else loop(g, free)
        }, "mac-audio").apply { if (here) priority = Thread.MAX_PRIORITY; start() }
    }

    /** Sessions on the phone that have been stopped and still translate their last phrase: where its lines go. */
    private val ending = java.util.concurrent.ConcurrentHashMap<Int, Ending>()
    private class Ending(val rest: (Line) -> Unit, val done: () -> Unit)
    /** The phone's models are in use: by the session that runs, or by one that ends. */
    val needsModels: Boolean get() = phoneSession || ending.isNotEmpty()
    /** The last session whose thread is over: it may end by itself, without its models. On the main thread. */
    private var over = 0
    /** The audio thread has let the microphone go. */
    private var released = CountDownLatch(0)

    /**
     * Returns at once: the microphone is let go by the session's own thread, and the next session waits for that ([start]).
     * A session on the phone may still translate the phrase that was open: [rest] gets its lines, then [done] is called;
     * both on the main thread, [done] always.
     */
    fun stop(rest: (Line) -> Unit = {}, done: () -> Unit = {}) {
        if (!running) { ui(done); return }
        if (phoneSession && over != gen) ending[gen] = Ending(rest, done) else ui(done)
        gen++
        running = false
        ws?.close(1000, "stop"); ws = null; online = false
        sink = null; recorder = null; paused = false; phone = null; phoneSession = false
        conn = Conn.OFF; input = null; trouble = null; far = false; partial = ""; partialRu = ""; rttMs = null
        Trace.event("mac_stop", "dropped_s" to droppedS)
    }

    /** The 👩/👨 button: "f", "m" or "" (auto). Sent at once when the Mac is connected, and in every hello. */
    fun chooseOtherGender(g: String) {
        val v = g.takeIf { it == "f" || it == "m" } ?: ""
        if (v == otherGender) return
        otherGender = v
        phone?.chosen = v
        ws?.send(JSONObject().put("t", "gender").put("other", v.ifEmpty { JSONObject.NULL }).toString())
    }

    /** The Mac reads the translation. The names are BlueTTS's, its spare voice; Silero picks its own by gender. */
    @Volatile var blueVoice = false
        private set

    fun setBlueVoice(on: Boolean) {
        if (on == blueVoice) return
        blueVoice = on
        ws?.send(hello())
    }

    /** A frame from the sound lab ([SoundLab]); dropped while the Mac is not connected (the next hello sends it again). */
    fun send(d: JSONObject) { ws?.send(d.toString()) }

    private fun hello(): String = JSONObject().put("t", "hello").put("device", Build.MODEL)
        .put("mode", if (source == Source.CALL) "call" else "meeting")
        .put("other_gender", otherGender.ifEmpty { JSONObject.NULL })
        .put("voice", if (blueVoice) JSONObject().put("f", "emma").put("m", "adam") else JSONObject())
        .toString()

    private fun connect(g: Int) {
        val u = url(appContext)
        if (u.isBlank()) { ui { conn = Conn.OFFLINE; detail = "Не задан адрес Мака" }; nextTry = SystemClock.elapsedRealtime() + RETRY_MS; return }
        // the first try shows «Подключаюсь»; a retry after a loss keeps «Мак недоступен» until the Mac answers
        ui { if (conn == Conn.OFF) conn = Conn.CONNECTING }
        val req = Request.Builder().url(u).header("X-Tirgum-Device", Build.MODEL.replace(' ', '-')).build()
        ws = http.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (g != gen) return webSocket.cancel()
                lastHeard = SystemClock.elapsedRealtime()
                webSocket.send(hello())
                if (SoundLab.active && source == Source.MIC) webSocket.send(SoundLab.config.macFrame().toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (g != gen) return
                lastHeard = SystemClock.elapsedRealtime()
                val d = runCatching { JSONObject(text) }.getOrNull() ?: return
                if (SoundLab.active) when (d.optString("t")) { "lab", "card", "final" -> ui { SoundLab.onMac(d) } }
                when (d.optString("t")) {
                    "ready" -> { online = true; ui { conn = Conn.ONLINE; detail = "" }; Trace.event("mac_online", "mt" to d.optString("mt_device")) }
                    "loading" -> ui { detail = "Мак загружает модели" }
                    "pong" -> { val c = d.optLong("c"); ui { rttMs = System.currentTimeMillis() - c } }
                    "partial" -> heard(g, d.optString("he"), d.optString("ru"))
                    "card" -> {
                        // only a closed phrase waiting for its final pass: the open one is `partial`
                        val id = d.optInt("id")
                        if (d.optBoolean("final")) settled(g, id)
                        else if (d.optBoolean("closed")) draft(g, Line(id, d.optString("he"), d.optString("ru"), null, final = false))
                    }
                    "final" -> final(g, Line(d.optInt("id"), d.optString("he"), d.optString("ru"),
                        if (d.has("t_ru") && d.has("t_voice_end")) d.optDouble("t_ru") - d.optDouble("t_voice_end") else null))
                    "voice" -> {
                        val pcm = runCatching { android.util.Base64.decode(d.optString("pcm"), android.util.Base64.DEFAULT) }.getOrNull()
                        if (pcm == null || pcm.size < 2) sink?.voiceFailed(d.optInt("id"))
                        else sink?.voice(d.optInt("id"), pcm, d.optInt("sr", 16000))
                    }
                    "gender" -> if (d.optBoolean("auto")) gender(g, d.optString("other"), d.optString("why"))
                    "busy" -> { online = false; val m = d.optString("msg"); ui { conn = Conn.BUSY; detail = m }; Trace.event("mac_busy", "msg" to m) }
                    "err" -> { val m = d.optString("msg"); ui { detail = m }; Trace.event("mac_err", "msg" to m) }
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = lost(g, webSocket, "закрыто: $code $reason")
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) =
                lost(g, webSocket, when (response?.code) {
                    null -> t.message ?: t.javaClass.simpleName
                    502 -> "сервер на Маке не запущен"
                    403 -> "доступ запрещён (allow.txt на Маке)"
                    else -> "HTTP ${response.code}"
                })
        })
    }

    // ---- what is heard, from the Mac or from the phone's engine

    private fun heard(g: Int, he: String, ru: String) = ui { if (g == gen) { partial = he; partialRu = if (he.isBlank()) "" else ru } }

    private fun settled(g: Int, id: Int) = ui {
        if (g != gen) return@ui
        val at = lines.indexOfFirst { it.id == id }
        if (at >= 0 && !lines[at].final) lines.removeAt(at)
        sink?.settled(id)
    }

    private fun draft(g: Int, line: Line) = ui {
        if (g != gen) { ending[g]?.rest?.invoke(line); return@ui }
        val at = lines.indexOfFirst { it.id == line.id }
        if (at >= 0) { if (!lines[at].final) lines[at] = line } else insert(line)
        sink?.draft(line)
    }

    private fun final(g: Int, line: Line) = ui {
        if (g != gen) { ending[g]?.rest?.invoke(line); return@ui }
        val at = lines.indexOfFirst { it.id == line.id }
        if (at >= 0) lines[at] = line else insert(line)
        sink?.final(line)
    }

    private fun gender(g: Int, other: String, why: String) {
        val v = other.takeIf { it == "f" || it == "m" } ?: ""
        Trace.event("other_gender_heard", "to" to v, "why" to why)
        ui { if (g == gen) heardGender = v }
    }

    /** A new line in the order of the phrases (a final can come after a later phrase's draft). */
    private fun insert(line: Line) {
        val at = lines.indexOfFirst { it.id > line.id }
        if (at >= 0) lines.add(at, line) else lines.add(line)
        if (lines.size > 200) lines.removeAt(0)
    }

    private fun lost(g: Int, socket: WebSocket, why: String) {
        if (g != gen || socket !== ws) return
        ws = null; online = false
        nextTry = SystemClock.elapsedRealtime() + RETRY_MS
        Trace.event("mac_lost", "why" to why)
        ui { if (conn != Conn.BUSY) { conn = Conn.OFFLINE; detail = why }; partial = ""; partialRu = ""; rttMs = null }
    }

    /** Only the microphone: a call's sound has words of its own ([detail]). On the audio thread. */
    private fun trouble(g: Int, lost: Boolean, silenced: Boolean) {
        if (source != Source.MIC) return
        val t = if (lost) MicTrouble.LOST else if (silenced) MicTrouble.SILENCED else null
        ui { if (g == gen && t != trouble) { trouble = t; Trace.event("mic_trouble", "what" to t?.name); sink?.trouble() } }
    }

    @SuppressLint("MissingPermission")
    private fun open(both: Boolean = false): AudioInput? = when (source) {
        Source.CALL -> App.core.calls.open(both).also { if (it == null) ui { detail = tr(R.string.call_sound_failed, App.core.calls.lastError) } }
        Source.MIC -> appContext.getSystemService(AudioManager::class.java).let { am ->
            if (SoundLab.active) SoundLab.open(appContext, am)
            else ListenInput.open(am)
        }
    }

    /** The session on the phone: the models, then the audio goes to [PhoneEngine]. */
    private fun phoneLoop(g: Int, free: CountDownLatch) {
        val session = g
        var inp: AudioInput? = null
        var engine: PhoneEngine? = null
        /** It takes the sound. Without it a session that is recorded goes on for the recording alone. */
        var works = false
        fun broke(why: String) {
            works = false
            ui { if (g == gen) { phone = null; conn = Conn.OFFLINE; detail = if (recorder == null) why else tr(R.string.engine_stopped_rec) + "\n" + why } }
        }
        // before the models: the first words of a call are said while they load
        val call = if (source != Source.CALL) null else CallSound(::open, { b -> if (!paused && g == gen) { recorder?.left(b, b.size); SessionStats.sound(SessionStats.Side.HEARD, b, b.size) } },
            { label -> ui { if (g == gen) { input = label; sink?.input(label) } } }, { f -> Trace.event("call_sound", *f.toList().toTypedArray()) },
            emptyAfter = { if (!CallWatch.bound) CallSound.EMPTY_UNKNOWN else if (CallWatch.active != null) CallSound.EMPTY else null },
            trouble = { t ->
                val why = when (t) {
                    CallSound.Trouble.CLOSED -> tr(R.string.call_sound_failed, App.core.calls.lastError)
                    CallSound.Trouble.EMPTY -> tr(R.string.call_sound_empty)
                    null -> null
                }
                Trace.event("call_sound", "trouble" to t?.name)
                ui { if (g == gen) noSound = why }
            }).also { sound = it }
        try {
            ui { if (g == gen) { conn = Conn.CONNECTING; detail = if (PhoneModels.isLoaded) "" else tr(R.string.loading_models) } }
            val models = PhoneModels.get(appContext)
            if (models == null) broke(PhoneModels.error)
            else runCatching { PhoneEngine(models, source == Source.CALL, { exact && GemmaMt.loaded }, { App.core.activityVisible && !hot && (call?.behind ?: 0) < CATCHING_UP }, object : PhoneEngine.Out {
                override fun partial(he: String, ru: String) { heard(g, he, ru) }
                override fun draft(id: Int, he: String, ru: String, doubt: app.tirgumlive.live.Doubt) { this@MacLink.draft(g, Line(id, he, ru, null, final = false, doubt)) }
                override fun settled(id: Int) { this@MacLink.settled(g, id) }
                override fun final(id: Int, he: String, ru: String, latencyS: Double, doubt: app.tirgumlive.live.Doubt) { this@MacLink.final(g, Line(id, he, ru, latencyS, doubt = doubt)) }
                override fun gender(g: String, why: String) { this@MacLink.gender(session, g, why) }
                override fun far(on: Boolean) { ui { if (g == gen) far = on && !farHidden } }
                override fun exact(why: String) { ui { if (g == gen) sink?.exact(why) } }
            }) }.onSuccess {
                engine = it; works = true
                it.chosen = otherGender; phone = it
                ui { if (g == gen) { conn = Conn.ONLINE; detail = "" } }
            }.onFailure { Trace.error("phone_engine", it); broke(tr(R.string.engine_stopped, it.message.orEmpty())) }
            fun hear(x: FloatArray) {
                if (works) runCatching { engine!!.audio(x) }.onFailure { Trace.error("phone_engine", it); broke(tr(R.string.engine_stopped, it.message.orEmpty())) }
            }
            val chunk = ShortArray(AudioInput.RATE / 10)
            val gain = MicGain(whenQuiet = true)
            var silenced = false
            var named: String? = null                    // the input's name on the screen: the microphone may be changed while it is open
            val again = Reopening { lost -> trouble(g, lost, silenced) }
            var quiet = 0
            val power = appContext.getSystemService(android.os.PowerManager::class.java)
            var blocks = 0
            while (g == gen && (works || recorder != null)) {
                if (blocks++ % HEAT_BLOCKS == 0) hot = power.currentThermalStatus >= android.os.PowerManager.THERMAL_STATUS_MODERATE
                if (call != null) {
                    val b = call.take() ?: continue
                    SessionStats.behind(call.behind)
                    if (!paused) hear(FloatArray(b.size) { b[it] / 32768f })
                    continue
                }
                if (paused) {
                    // «Пауза» lets the microphone go; a few seconds of a quiet room end the phrase that was open
                    if (inp != null) { inp.close(); inp = null; quiet = 0; engine?.rest(); ui { if (g == gen) { input = null; sink?.input(null) } } }
                    if (quiet < PAUSE_CHUNKS) { quiet++; hear(FloatArray(chunk.size) { (Math.random() * .002 - .001).toFloat() }) }
                    Thread.sleep(100)
                    continue
                }
                if (inp == null) {
                    inp = open()
                    val label = inp?.label
                    named = label
                    ui { if (g == gen) { input = label; sink?.input(label) } }
                    if (inp == null) { again.failed(opened = false); continue }
                }
                val n = inp.read(chunk)
                if (n < 0) { inp.close(); inp = null; ui { if (g == gen) { input = null; sink?.input(null) } }; again.failed(opened = true); continue }
                if (n > 0) again.heard()
                if (inp.silenced != silenced) { silenced = inp.silenced; trouble(g, lost = false, silenced) }
                inp.label.let { l -> if (l != named) { named = l; ui { if (g == gen) { input = l; sink?.input(l) } } } }
                if (n == 0 || paused || g != gen) continue
                recorder?.left(chunk, n)
                SessionStats.sound(SessionStats.Side.HEARD, chunk, n)
                val x = FloatArray(n) { chunk[it] / 32768f }
                if (LiveSettings.micGain) gain.process(x, n)
                hear(x)
            }
        } catch (e: Throwable) {
            Trace.error("phone_engine", e)
            ui { if (g == gen) { conn = Conn.OFFLINE; detail = tr(R.string.engine_stopped, e.message.orEmpty()) } }
        } finally {
            inp?.close()
            call?.close()
            if (sound === call) sound = null
            free.countDown()
            runCatching { engine?.finish() }.onFailure { Trace.error("phone_engine", it) }
            engine?.close()
            // after the lines that are already on their way to the main thread
            ui { over = g; ending.remove(g)?.done?.invoke() }
        }
    }

    private fun loop(g: Int, free: CountDownLatch) {
        // a link the last session's thread opened while it was being stopped
        ws?.cancel(); ws = null; online = false
        val chunk = ShortArray(AudioInput.RATE / 10)
        val floats = FloatArray(chunk.size)
        val gain = MicGain()
        val bytes = ByteBuffer.allocate(chunk.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        var inp: AudioInput? = null
        var lastPing = 0L
        var silenced = false
        var named: String? = null
        val again = Reopening { lost -> trouble(g, lost, silenced) }
        try {
            while (g == gen) {
                val now = SystemClock.elapsedRealtime()
                // the link: connect, notice a silent Mac, ping for the round trip shown on the screen
                if (ws == null && now >= nextTry) connect(g)
                if (online && now - lastHeard > SILENT_MS) {
                    ws?.let { w -> lost(g, w, "нет ответа ${SILENT_MS / 1000} с"); w.cancel() }
                }
                if (online && now - lastPing > 2000) {
                    lastPing = now; ws?.send(JSONObject().put("t", "ping").put("c", System.currentTimeMillis()).toString())
                }
                if (inp != null && SoundLab.active && SoundLab.takeReopen()) {
                    inp.close(); inp = null
                }
                if (inp == null) {
                    inp = open()
                    val label = inp?.label
                    named = label
                    ui { if (g == gen) { input = label; sink?.input(label) } }
                    if (inp == null) { again.failed(opened = false); continue }
                }
                val n = inp.read(chunk)
                if (n < 0) { inp.close(); inp = null; ui { if (g == gen) { input = null; sink?.input(null) } }; again.failed(opened = true); continue }
                if (n > 0) again.heard()
                if (inp.silenced != silenced) { silenced = inp.silenced; trouble(g, lost = false, silenced) }
                inp.label.let { l -> if (l != named) { named = l; ui { if (g == gen) { input = l; sink?.input(l) } } } }
                if (n == 0) continue
                val lab = SoundLab.active && source == Source.MIC
                if (lab) SoundLab.meter(chunk, n)
                if (paused || g != gen) continue
                recorder?.left(chunk, n)
                if (!online) { val s = n.toDouble() / AudioInput.RATE; ui { droppedS += s }; continue }   // thrown away, never queued
                val g = if (lab) SoundLab.gain() else if (source == Source.MIC && LiveSettings.micGain) gain else null
                if (g != null) {
                    for (i in 0 until n) floats[i] = chunk[i] / 32768f
                    g.process(floats, n)
                    for (i in 0 until n) chunk[i] = (floats[i] * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                }
                if (lab) SoundLab.tap(chunk, n)
                bytes.clear(); for (i in 0 until n) bytes.putShort(chunk[i])
                ws?.send(bytes.array().toByteString(0, n * 2))
            }
        } catch (e: Exception) {
            Trace.event("mac_audio_error", "error" to e.toString())
            ui { if (g == gen) detail = tr(R.string.sound_error, e.message.orEmpty()) }
        } finally {
            inp?.close()
            free.countDown()
        }
    }
}
