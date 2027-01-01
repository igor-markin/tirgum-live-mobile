package app.tirgumlive

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.MicrophoneInfo
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Which microphone a «Микрофон» session listens with (0.56.0). [USUAL] is how the app always did. */
enum class Listen(val key: String, val sign: String, val title: String, val hint: String) {
    USUAL("usual", "🎤", "Как обычно", "микрофон выбирает Android"),
    AWAY("away", "👤", "Слушать собеседника", "просим Android слушать в сторону от тебя"),
    BACK("back", "📷", "Задний микрофон", "тот, что у блока камер"),
    /** Only in the speakerphone trial ([CallMics]). */
    AUTO("auto", "🎙", "Сам выбирает", "в звонке берёт тот микрофон, которому лучше слышно собеседника");

    companion object {
        val offered = entries.filter { it != AUTO || BuildConfig.SPEAKER_CALL }
        fun of(key: String?) = offered.firstOrNull { it.key == key } ?: if (BuildConfig.SPEAKER_CALL) AUTO else USUAL
    }
}

/**
 * «Проверить микрофоны» (0.56.0): the owner records each built-in microphone, without processing and as the app records,
 * starting and stopping by hand (0.56.1), and the screen says how far the speech rises over the background. Android may not
 * give the microphone asked for, so the input it opened is read back ([AudioRecord.getRoutedDevice]) and said as it is. Not
 * [AudioRecord.getActiveMicrophones]: the Pixel 10 names the bottom one there while its back one records (0.56.1).
 * «Записать все сразу» (0.56.2) records the microphones as the channels of one record: the same speech and noise for all.
 * Each recording is a WAV in files/mic_check with a line in its log.jsonl; they stay until the owner deletes them.
 */
object MicCheck {
    enum class Mode(val title: String) { RAW("Без обработки"), USUAL("Обычный, как в Тиргуме") }

    /** A microphone as Android describes it. */
    data class Mic(val id: Int, val place: Place, val android: String)

    enum class Place(val sign: String, val title: String) {
        BOTTOM("⬇", "Нижний, у зарядки"), TOP("⬆", "Верхний, у селфи-камеры"), BACK("📷", "Задний, у блока камер"),
        UNKNOWN("？", "Место неизвестно"),
    }

    data class Take(val mic: Mic, val mode: Mode, val source: String, val chosen: Boolean, val who: String,
                    val level: Level?, val file: File?, val error: String = "", val seconds: Double = 0.0)

    /** The line being recorded; [since] 0 while the microphone is still opening. */
    data class Busy(val mic: Int, val mode: Mode, val since: Long = 0)

    /** One channel of «Записать все сразу»: [why] there is nothing to hear in it, else empty. */
    data class Channel(val n: Int, val level: Level?, val file: File?, val why: String = "")
    data class All(val channels: List<Channel>, val seconds: Double)

    /** Loud tenth against quiet tenth of the recording, dBFS. */
    data class Level(val speech: Double, val floor: Double) { val over get() = speech - floor }

    val mics = mutableStateListOf<Mic>()
    val takes = mutableStateListOf<Take>()
    var line by mutableStateOf(""); private set
    var all by mutableStateOf<All?>(null); private set
    var rawGiven by mutableStateOf(true); private set       // Android has a source without processing
    var busy by mutableStateOf<Busy?>(null); private set
    var files by mutableStateOf(0); private set
    var playing by mutableStateOf<File?>(null); private set

    const val LIMIT_S = 600                               // a forgotten recording ends by itself
    const val ALL = -1                                    // [Busy.mic] of «Записать все сразу»
    private const val ALL_LIMIT_S = 180                   // 0.4 MB a second
    private const val HEADER = 44
    private const val SETTLE = 3                          // chunks of 100 ms before Android is asked who records, not kept
    private const val LOG = "log.jsonl"
    private val main = Handler(Looper.getMainLooper())
    private fun ui(block: () -> Unit) { main.post(block) }
    @Volatile private var asked = false                   // to stop
    @Volatile private var play = 0

    // ---------------------------------------------------------------- the microphones

    /**
     * Where a microphone is. [y] and [z]: metres from the phone's bottom and back, null when Android does not say;
     * [facing]: the z of where it points (-1: away from the screen).
     */
    fun place(address: String, description: String, y: Float?, facing: Float?): Place {
        val name = "$address $description".lowercase(Locale.US)
        return when {
            "back" in name || "rear" in name -> Place.BACK
            "bottom" in name -> Place.BOTTOM
            "top" in name || "front" in name -> Place.TOP
            facing != null && facing < -.7f && y != null && y > .08f -> Place.BACK
            y == null -> Place.UNKNOWN
            y < .04f -> Place.BOTTOM
            y > .1f -> Place.TOP
            else -> Place.UNKNOWN
        }
    }

    private fun known(c: MicrophoneInfo.Coordinate3F, unknown: MicrophoneInfo.Coordinate3F) =
        c.takeIf { it.x != unknown.x && it.y != unknown.y && it.z != unknown.z }

    private fun describe(m: MicrophoneInfo): Mic {
        val pos = known(m.position, MicrophoneInfo.POSITION_UNKNOWN); val dir = known(m.orientation, MicrophoneInfo.ORIENTATION_UNKNOWN)
        val where = when (m.location) {
            MicrophoneInfo.LOCATION_MAINBODY -> "корпус"; MicrophoneInfo.LOCATION_MAINBODY_MOVABLE -> "подвижная часть"
            MicrophoneInfo.LOCATION_PERIPHERAL -> "внешнее устройство"; else -> "место не указано"
        }
        fun cm(v: Float) = String.format(Locale.US, "%.1f", v * 100)
        val android = listOfNotNull("№ ${m.id}", m.description.ifBlank { null }, "адрес «${m.address}»", where,
            pos?.let { "от левого края ${cm(it.x)}, от низа ${cm(it.y)}, от задней крышки ${cm(it.z)} см" } ?: "координат нет",
            dir?.let { String.format(Locale.US, "смотрит (%.1f, %.1f, %.1f)", it.x, it.y, it.z) }).joinToString(" · ")
        return Mic(m.id, place(m.address, m.description, pos?.y, dir?.z), android)
    }

    private fun builtIn(am: AudioManager): List<MicrophoneInfo> =
        runCatching { am.microphones }.getOrDefault(emptyList()).filter { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }

    private fun raw(am: AudioManager) = am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"

    private fun devices(am: AudioManager) =
        am.getDevices(AudioManager.GET_DEVICES_INPUTS).filter { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }

    /** The input of the back microphone, null when Android lists none. */
    fun back(am: AudioManager): AudioDeviceInfo? =
        runCatching { devices(am) }.getOrDefault(emptyList()).firstOrNull { place(it.address, "", null, null) == Place.BACK }

    fun look(context: Context) {
        val am = context.getSystemService(AudioManager::class.java)
        mics.clear(); mics += builtIn(am).map(::describe)
        val dir = dir(context)
        takes.clear(); takes += runCatching { File(dir, LOG).readLines() }.getOrDefault(emptyList()).mapNotNull { read(it, dir) }
        all = runCatching { File(dir, LOG).readLines() }.getOrDefault(emptyList()).mapNotNull { readAll(it, dir) }.lastOrNull()
        rawGiven = raw(am)
        files = count(dir)
    }

    // ---------------------------------------------------------------- the files

    private fun dir(context: Context) = File(context.getExternalFilesDir(null), "mic_check")
    private fun count(dir: File) = dir.listFiles { f -> f.name.endsWith(".wav") }?.size ?: 0

    /** mic23_back_raw_2026-12-20_19-05-12.wav */
    fun name(mic: Mic, mode: Mode, at: Date) =
        "mic${mic.id}_${mic.place.name}_${mode.name}_".lowercase(Locale.US) + SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(at) + ".wav"

    /** The header of a 16-bit WAV with [bytes] of sound. */
    fun header(bytes: Int, rate: Int = AudioInput.RATE, channels: Int = 1): ByteArray = ByteBuffer.allocate(HEADER).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()); putInt(36 + bytes); put("WAVEfmt ".toByteArray()); putInt(16)
        putShort(1); putShort(channels.toShort()); putInt(rate); putInt(rate * 2 * channels); putShort((2 * channels).toShort()); putShort(16)
        put("data".toByteArray()); putInt(bytes)
    }.array()

    /** A line of the log; numbers rounded to a tenth. */
    fun write(t: Take, at: Date, routed: String, active: String): String {
        return JSONObject().put("at", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(at)).put("file", t.file?.name)
            .put("mic", t.mic.id).put("place", t.mic.place.name).put("android", t.mic.android).put("mode", t.mode.name)
            .put("source", t.source).put("rate", AudioInput.RATE).put("routed", routed).put("active", active).put("chosen", t.chosen).put("who", t.who)
            .put("seconds", tenth(t.seconds)).put("speech_db", t.level?.let { tenth(it.speech) }).put("floor_db", t.level?.let { tenth(it.floor) })
            .put("over_db", t.level?.let { tenth(it.over) }).toString()
    }

    private fun tenth(v: Double) = (v * 10).roundToInt() / 10.0

    /** A take back from its line, null when the file is gone; a refusal of 0.56.1 was read from the wrong place and is left out. */
    fun read(line: String, dir: File): Take? = runCatching {
        val j = JSONObject(line); if (!j.has("routed") && !j.getBoolean("chosen")) return null
        val f = File(dir, j.getString("file")).takeIf { it.isFile } ?: return null
        Take(Mic(j.getInt("mic"), Place.valueOf(j.getString("place")), j.getString("android")), Mode.valueOf(j.getString("mode")),
            j.getString("source"), j.getBoolean("chosen"), j.getString("who"),
            if (j.has("speech_db")) Level(j.getDouble("speech_db"), j.getDouble("floor_db")) else null, f, seconds = j.getDouble("seconds"))
    }.getOrNull()

    fun writeAll(a: All, at: Date, file: File, vararg more: Pair<String, Any?>): String = JSONObject()
        .put("at", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(at)).put("file", file.name).put("seconds", tenth(a.seconds))
        .put("channels", JSONArray(a.channels.map { c -> JSONObject().put("n", c.n).put("file", c.file?.name).put("why", c.why)
            .put("speech_db", c.level?.let { tenth(it.speech) }).put("floor_db", c.level?.let { tenth(it.floor) }) }))
        .apply { for ((k, v) in more) put(k, v) }.toString()

    fun readAll(line: String, dir: File): All? = runCatching {
        val j = JSONObject(line); val l = j.getJSONArray("channels")
        All((0 until l.length()).map { i ->
            val c = l.getJSONObject(i)
            Channel(c.getInt("n"), if (c.has("speech_db")) Level(c.getDouble("speech_db"), c.getDouble("floor_db")) else null,
                if (c.has("file")) File(dir, c.getString("file")).takeIf { it.isFile } ?: return null else null, c.getString("why"))
        }, j.getDouble("seconds"))
    }.getOrNull()

    /** «Удалить записи»: the recordings and their log; the owner has confirmed. */
    fun deleteAll(context: Context) {
        if (busy != null) return
        stopPlaying(); dir(context).deleteRecursively(); takes.clear(); all = null
        File(context.noBackupFilesDir, "mic_check").deleteRecursively()       // where 0.56.0 kept them
        files = count(dir(context))
        line = if (files == 0) "✓ Записи удалены" else "✕ Удалились не все записи, осталось: $files"
    }

    // ---------------------------------------------------------------- the levels

    /** The loudness of a chunk, dBFS. */
    fun loud(x: ShortArray): Double {
        var s = 0.0
        for (v in x) s += v.toDouble() * v
        return 20 * log10(sqrt(s / x.size) / 32768 + 1e-6)
    }

    /** The speech over the background: the 90th and the 10th percentile of the 100 ms levels [chunks]; null when under 1 s. */
    fun level(chunks: List<Double>): Level? {
        if (chunks.size < 10) return null
        val db = chunks.sorted()
        return Level(db[(db.size * 9) / 10], db[db.size / 10])
    }

    // ---------------------------------------------------------------- recording

    private class Got(val level: Level?, val seconds: Double, val chosen: Boolean, val who: String, val routed: String, val active: String)

    /** Fills [buf]; false when the record stopped. */
    internal fun fill(r: AudioRecord, buf: ShortArray): Boolean {
        var n = 0
        while (n < buf.size) { val got = r.read(buf, n, buf.size - n); if (got <= 0) return false; n += got }
        return true
    }

    private fun bytes(x: ShortArray) = ByteBuffer.allocate(x.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply { asShortBuffer().put(x) }.array()

    /** A WAV being written: its header gets the length at the end. */
    internal class Wav(file: File, private val rate: Int = AudioInput.RATE, private val channels: Int = 1) : Closeable {
        private val f = RandomAccessFile(file, "rw").apply { setLength(0); write(header(0, rate, channels)) }
        private var n = 0
        fun add(x: ShortArray) { f.write(bytes(x)); n += x.size * 2 }
        override fun close() { f.seek(0); f.write(header(n, rate, channels)); f.close() }
    }

    /** What Android says records: every microphone with its channels. For the log only. */
    private fun active(r: AudioRecord) = runCatching { r.activeMicrophones }.getOrDefault(emptyList())
        .joinToString("; ") { m -> "${m.address} " + m.channelMapping.joinToString(",") { "${it.first}:${it.second}" } }

    /** One channel of interleaved frames, each [k] frames made one by their mean. */
    fun down(buf: ShortArray, channels: Int, index: Int, k: Int) = ShortArray(buf.size / channels / k) { i ->
        var s = 0
        for (j in 0 until k) s += buf[(i * k + j) * channels + index]
        (s / k).toShort()
    }

    @SuppressLint("MissingPermission")
    internal fun open(source: Int, channels: Int): AudioRecord? {
        val f = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
        if (channels == 1) f.setSampleRate(AudioInput.RATE).setChannelMask(AudioFormat.CHANNEL_IN_MONO)
        else f.setSampleRate(48000).setChannelIndexMask((1 shl channels) - 1)
        val r = runCatching {
            AudioRecord.Builder().setAudioSource(source).setAudioFormat(f.build()).setBufferSizeInBytes(48000 * 2 * channels).build()
        }.getOrNull() ?: return null
        if (r.state != AudioRecord.STATE_INITIALIZED || r.channelCount != channels) { r.release(); return null }
        return r
    }

    /** Records one microphone, asked for by its input, in [file] until [asked]. */
    private fun record(am: AudioManager, mic: MicrophoneInfo, source: Int, file: File): Got? {
        val r = open(source, 1) ?: return null
        try {
            devices(am).firstOrNull { it.address == mic.address }?.let { r.setPreferredDevice(it) }
            r.startRecording()
            val x = ShortArray(AudioInput.RATE / 10)
            repeat(SETTLE) { if (!fill(r, x)) return null }
            if (asked) return null
            val first = r.routedDevice; val active = active(r)
            ui { busy = busy?.copy(since = SystemClock.elapsedRealtime()) }
            val db = ArrayList<Double>()
            Wav(file).use { w -> while (!asked && db.size < LIMIT_S * 10 && fill(r, x)) { w.add(x); db += loud(x) } }
            val last = r.routedDevice                                    // Android may have changed it meanwhile
            fun name(d: AudioDeviceInfo?) = if (d == null) "Android не сказал, какой" else
                builtIn(am).firstOrNull { d.type == AudioDeviceInfo.TYPE_BUILTIN_MIC && it.address == d.address }?.let { describe(it).place.title.lowercase() }
                    ?: "${d.productName} (${d.address})"
            val chosen = listOf(first, last).all { it?.type == AudioDeviceInfo.TYPE_BUILTIN_MIC && it.address == mic.address }
            val who = if (chosen) "вход «${mic.address}»" else if (first?.id == last?.id) name(first) else "сначала ${name(first)}, в конце ${name(last)}"
            return Got(level(db), db.size / 10.0, chosen, who, listOf(first, last).joinToString(" > ") { it?.address ?: "?" }, active)
        } finally {
            runCatching { r.stop() }; r.release()
        }
    }

    /** The channels of interleaved [buf] with a sound of their own: not silent and not a copy of an earlier one. */
    fun own(buf: ShortArray, channels: Int): List<Int> = (0 until channels).filter { c ->
        val at = c until buf.size step channels
        at.any { buf[it] != 0.toShort() } && (0 until c).none { e -> at.all { buf[it] == buf[it - c + e] } }
    }

    /** «Записать все сразу»: the microphones as the channels of one record, each channel also as a file of its own. */
    fun startAll(context: Context) {
        if (busy != null) return
        val app = context.applicationContext; val am = app.getSystemService(AudioManager::class.java)
        stopPlaying(); line = ""; asked = false; busy = Busy(ALL, Mode.USUAL)
        thread(name = "mic-check-all") {
            val dir = dir(app); val at = Date(); var got: All? = null; var say = ""
            var r: AudioRecord? = null; val tried = ArrayList<String>()
            try {
                dir.mkdirs()
                val bottom = devices(am).let { l -> l.firstOrNull { it.address == "bottom" } ?: l.firstOrNull() }
                var n = 0; var buf = ShortArray(0)
                for (c in listOf(3, 4, 2)) {
                    if (asked) break
                    val one = open(MediaRecorder.AudioSource.VOICE_RECOGNITION, c)
                    if (one == null) { tried += "$c: не открылось"; continue }
                    r = one; n = c
                    bottom?.let { one.setPreferredDevice(it) }              // not a headset
                    one.startRecording(); buf = ShortArray(one.sampleRate / 10 * c)
                    val ok = (0 until SETTLE).all { fill(one, buf) }
                    val own = if (ok) own(buf, c) else emptyList()
                    tried += "$c: каналы со своим звуком ${own.map { it + 1 }}"
                    if (own.size > 1) break
                    runCatching { one.stop() }; one.release(); r = null
                }
                val rec = r
                if (asked) say = "Остановлено раньше, чем пошла запись"
                else if (rec == null) say = "✕ Android не дал записать микрофоны одновременно (${tried.joinToString("; ")})"
                else {
                    val rate = rec.sampleRate; val k = rate / AudioInput.RATE; val routed = rec.routedDevice?.address; val active = active(rec)
                    val stem = "all_" + SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(at)
                    val whole = File(dir, "${stem}_${n}ch_48k.wav"); val one = List(n) { File(dir, "${stem}_ch${it + 1}.wav") }
                    val db = List(n) { ArrayList<Double>() }; val heard = HashSet<Int>()
                    ui { busy = busy?.copy(since = SystemClock.elapsedRealtime()) }
                    val wavs = one.map { Wav(it) }
                    try {
                        Wav(whole, rate, n).use { w ->
                            while (!asked && db[0].size < ALL_LIMIT_S * 10 && fill(rec, buf)) {
                                w.add(buf); heard += own(buf, n)
                                for (c in 0 until n) { val x = down(buf, n, c, k); wavs[c].add(x); db[c] += loud(x) }
                            }
                        }
                    } finally { wavs.forEach { it.close() } }
                    val a = All(List(n) { c -> if (c in heard) Channel(c + 1, level(db[c]), one[c])
                        else { one[c].delete(); Channel(c + 1, null, null, "пусто или копия другого канала") } }, db[0].size / 10.0)
                    val text = writeAll(a, at, whole, "source" to "VOICE_RECOGNITION", "rate" to rate, "routed" to routed, "active" to active, "tried" to tried.joinToString("; "))
                    File(dir, LOG).appendText(text + "\n"); got = a
                }
                Trace.event("mic_check_all", "seconds" to got?.seconds, "channels" to got?.channels?.size, "tried" to tried.joinToString("; "))
            } catch (e: Throwable) {
                say = "✕ Запись не удалась: ${e.message ?: e}"
                Trace.error("mic_check_all", e, "tried" to tried.joinToString("; "))
            } finally {
                r?.let { runCatching { it.stop() }; it.release() }
            }
            ui { got?.let { all = it }; line = say; files = count(dir); busy = null }
        }
    }

    /** «⏺ Записать» of one line: records until [stop]. */
    fun start(context: Context, mic: Mic, mode: Mode) {
        if (busy != null) return
        val app = context.applicationContext; val am = app.getSystemService(AudioManager::class.java)
        stopPlaying(); line = ""; asked = false; busy = Busy(mic.id, mode)
        thread(name = "mic-check") {
            val dir = dir(app); val at = Date(); val file = File(dir, name(mic, mode, at))
            val raw = mode == Mode.RAW && raw(am)
            val source = if (raw) "UNPROCESSED" else "VOICE_RECOGNITION"
            var take: Take? = null; var error = ""
            try {
                dir.mkdirs()
                val list = builtIn(am); val m = list.firstOrNull { it.id == mic.id } ?: error("Android больше не показывает этот микрофон")
                val g = record(am, m, if (raw) MediaRecorder.AudioSource.UNPROCESSED else MediaRecorder.AudioSource.VOICE_RECOGNITION, file)
                if (g == null || g.seconds == 0.0) { file.delete(); if (!asked) error = "микрофон не открылся" }
                else {
                    val t = Take(mic, mode, source, g.chosen, g.who, g.level, file, seconds = g.seconds); take = t
                    val text = write(t, at, g.routed, g.active)
                    File(dir, LOG).appendText(text + "\n")
                    Trace.event("mic_check", "take" to JSONObject(text))
                }
            } catch (e: Throwable) {
                error = e.message ?: e.toString()
                Trace.error("mic_check", e, "mic" to mic.android, "mode" to mode.name)
            }
            ui {
                if (take != null) takes += take else if (error.isNotEmpty()) takes += Take(mic, mode, source, false, "", null, null, error)
                else line = "Остановлено раньше, чем пошла запись"
                files = count(dir); busy = null
            }
        }
    }

    /** Ends the recording, which is kept, and the playing: «⏹ Стоп», leaving the screen, or a session that starts. */
    fun stop() { stopPlaying(); asked = true }

    // ---------------------------------------------------------------- playing

    /** How much louder a quiet recording is played: up to its peak at 0.9, 40 dB at most. */
    fun boost(x: ShortArray): Float {
        val peak = x.maxOfOrNull { abs(it.toInt()) } ?: 0
        return if (peak == 0) 1f else (.9f * 32767 / peak).coerceIn(1f, 100f)
    }

    fun play(f: File) {
        val same = playing == f
        stopPlaying(); if (same || busy != null) return
        playing = f; val mine = ++play
        thread(name = "mic-check-play") {
            runCatching {
                val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN).apply { position(HEADER) }.asShortBuffer()
                val x = ShortArray(b.remaining()).also { b.get(it) }; val g = boost(x)
                for (i in x.indices) x[i] = (x[i] * g).roundToInt().coerceIn(-32768, 32767).toShort()
                val t = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(AudioInput.RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(AudioInput.RATE).build()
                try {
                    t.play(); var at = 0
                    while (at < x.size && mine == play) { val n = t.write(x, at, minOf(1600, x.size - at)); if (n <= 0) break; at += n }
                    if (mine == play) { t.stop(); Thread.sleep(500) }     // stop() lets what is written be heard
                } finally { t.release() }
            }.exceptionOrNull()?.let { Trace.error("mic_check_play", it) }
            ui { if (mine == play) playing = null }
        }
    }

    private fun stopPlaying() { play++; playing = null }
}

/** The microphone of a «Микрофон» session for the owner's choice [Listen]; the usual one when Android refuses. */
object ListenInput {
    @Volatile var choice = Listen.of(null)

    /** Set by the measurements on a phone (SessionBench) only: a recording in place of the microphone. */
    @Volatile internal var replay: (() -> AudioInput)? = null

    fun open(am: AudioManager, listen: Listen = choice): AudioInput? = replay?.invoke() ?: if (listen == Listen.AUTO) auto(am) else MicInput(am, listen).takeIf { it.ok }

    /** A call the microphone is given in: one of the phone or of a messenger, while the trial's service is on. */
    private fun inCall(am: AudioManager) = SpeakerCallService.on && am.mode.let { it == AudioManager.MODE_IN_CALL || it == AudioManager.MODE_IN_COMMUNICATION }

    /** The best of all microphones during a call, the usual one otherwise; a call that begins or ends changes it. */
    private fun auto(am: AudioManager): AudioInput? {
        val call = inCall(am)
        if (!call) CallMics.forget()
        val input = (if (call) CallMics.open(am) else null) ?: MicInput(am).takeIf { it.ok } ?: return null
        return Until(input) { inCall(am) != call }
    }
}
