package com.markin.hebrewlive

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.MicrophoneDirection
import android.media.MicrophoneInfo
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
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
    BACK("back", "📷", "Задний микрофон", "тот, что у блока камер");

    companion object { fun of(key: String?) = entries.firstOrNull { it.key == key } ?: USUAL }
}

/** How Android let the app have one microphone: by its input device, or as one channel of all of them. */
sealed class MicWay {
    data class Device(val address: String) : MicWay()
    data class Channel(val index: Int, val of: Int) : MicWay()

    fun save() = when (this) { is Device -> "dev:$address"; is Channel -> "ch:$index/$of" }

    companion object {
        fun read(s: String?): MicWay? = when {
            s == null -> null
            s.startsWith("dev:") -> Device(s.removePrefix("dev:"))
            s.startsWith("ch:") -> s.removePrefix("ch:").split("/").mapNotNull { it.toIntOrNull() }
                .takeIf { it.size == 2 && it[0] in 0 until it[1] }?.let { Channel(it[0], it[1]) }
            else -> null
        }
    }
}

/**
 * «Проверить микрофоны» (0.56.0): the owner records each built-in microphone, without processing and as the app records,
 * starting and stopping by hand (0.56.1), and the screen says how far the speech rises over the background. Android may not
 * give the microphone asked for, so what recorded is read back ([AudioRecord.getActiveMicrophones]) and said as it is.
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

    /** Loud tenth against quiet tenth of the recording, dBFS. */
    data class Level(val speech: Double, val floor: Double) { val over get() = speech - floor }

    val mics = mutableStateListOf<Mic>()
    val takes = mutableStateListOf<Take>()
    var line by mutableStateOf(""); private set
    var busy by mutableStateOf<Busy?>(null); private set
    var files by mutableStateOf(0); private set
    var playing by mutableStateOf<File?>(null); private set

    const val LIMIT_S = 600                               // a forgotten recording ends by itself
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

    private fun devices(am: AudioManager) =
        am.getDevices(AudioManager.GET_DEVICES_INPUTS).filter { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }

    fun look(context: Context) {
        val am = context.getSystemService(AudioManager::class.java)
        mics.clear(); mics += builtIn(am).map(::describe)
        val dir = dir(context)
        takes.clear(); takes += runCatching { File(dir, LOG).readLines() }.getOrDefault(emptyList()).mapNotNull { read(it, dir) }
        files = count(dir)
    }

    // ---------------------------------------------------------------- the files

    private fun dir(context: Context) = File(context.getExternalFilesDir(null), "mic_check")
    private fun count(dir: File) = dir.listFiles { f -> f.name.endsWith(".wav") }?.size ?: 0

    /** mic23_back_raw_2026-12-20_19-05-12.wav */
    fun name(mic: Mic, mode: Mode, at: Date) =
        "mic${mic.id}_${mic.place.name}_${mode.name}_".lowercase(Locale.US) + SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(at) + ".wav"

    /** The header of a mono 16-bit WAV with [bytes] of sound. */
    fun header(bytes: Int, rate: Int = AudioInput.RATE): ByteArray = ByteBuffer.allocate(HEADER).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()); putInt(36 + bytes); put("WAVEfmt ".toByteArray()); putInt(16)
        putShort(1); putShort(1); putInt(rate); putInt(rate * 2); putShort(2); putShort(16)
        put("data".toByteArray()); putInt(bytes)
    }.array()

    /** A line of the log; numbers rounded to a tenth. */
    fun write(t: Take, at: Date, sourceRate: Int): String {
        fun tenth(v: Double) = (v * 10).roundToInt() / 10.0
        return JSONObject().put("at", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(at)).put("file", t.file?.name)
            .put("mic", t.mic.id).put("place", t.mic.place.name).put("android", t.mic.android).put("mode", t.mode.name)
            .put("source", t.source).put("rate", AudioInput.RATE).put("source_rate", sourceRate).put("chosen", t.chosen).put("who", t.who)
            .put("seconds", tenth(t.seconds)).put("speech_db", t.level?.let { tenth(it.speech) }).put("floor_db", t.level?.let { tenth(it.floor) })
            .put("over_db", t.level?.let { tenth(it.over) }).toString()
    }

    /** A take back from its line, null when the file is gone. */
    fun read(line: String, dir: File): Take? = runCatching {
        val j = JSONObject(line); val f = File(dir, j.getString("file")).takeIf { it.isFile } ?: return null
        Take(Mic(j.getInt("mic"), Place.valueOf(j.getString("place")), j.getString("android")), Mode.valueOf(j.getString("mode")),
            j.getString("source"), j.getBoolean("chosen"), j.getString("who"),
            if (j.has("speech_db")) Level(j.getDouble("speech_db"), j.getDouble("floor_db")) else null, f, seconds = j.getDouble("seconds"))
    }.getOrNull()

    /** «Удалить записи»: the recordings and their log; the owner has confirmed. */
    fun deleteAll(context: Context) {
        if (busy != null) return
        stopPlaying(); dir(context).deleteRecursively(); takes.clear()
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

    private class Got(val level: Level?, val seconds: Double, val chosen: Boolean, val who: String, val way: MicWay?, val rate: Int)

    /** 100 ms of one channel of [channels] at 48 kHz, as 16 kHz; null when the record stopped. */
    private fun chunk(r: AudioRecord, channels: Int, index: Int): ShortArray? {
        val out = AudioInput.RATE / 10; val k = r.sampleRate / AudioInput.RATE
        val buf = ShortArray(out * k * channels); var n = 0
        while (n < buf.size) { val got = r.read(buf, n, buf.size - n); if (got <= 0) return null; n += got }
        return down(buf, channels, index, k)
    }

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

    /** One way to the microphone: opened, left to settle, asked who records; then kept in [file] until [asked] if [keep] says so. */
    private fun attempt(r: AudioRecord, mic: MicrophoneInfo, channels: Int, way: (Int) -> MicWay?, file: File, keep: (Boolean) -> Boolean): Got? {
        try {
            r.startRecording()
            repeat(SETTLE) { chunk(r, channels, 0) ?: return null }
            val active = runCatching { r.activeMicrophones }.getOrDefault(emptyList())
            // a channel of its own: the one Android maps to this microphone; alone in a mono record: only it is active
            val index = if (channels == 1) 0 else active.firstOrNull { it.id == mic.id }?.channelMapping
                ?.firstOrNull { it.second == MicrophoneInfo.CHANNEL_MAPPING_DIRECT && it.first in 0 until channels }?.first ?: -1
            val chosen = if (channels == 1) active.isNotEmpty() && active.all { it.id == mic.id } else index >= 0
            if (asked || !keep(chosen)) return null
            fun names(l: List<MicrophoneInfo>) = l.joinToString(", ") { describe(it).place.title.lowercase() }
            var who = if (active.isEmpty()) "Android не сказал, какой микрофон писал"
                else if (channels > 1 && chosen) "канал ${index + 1} из $channels"
                else names(active)
            ui { busy = busy?.copy(since = SystemClock.elapsedRealtime()) }
            val db = ArrayList<Double>(); var bytes = 0
            RandomAccessFile(file, "rw").use { f ->
                f.setLength(0); f.write(header(0))
                while (!asked && db.size < LIMIT_S * 10) {
                    val x = chunk(r, channels, maxOf(index, 0)) ?: break
                    f.write(ByteBuffer.allocate(x.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply { asShortBuffer().put(x) }.array())
                    db += loud(x); bytes += x.size * 2
                }
                f.seek(0); f.write(header(bytes))
            }
            // Android may have changed the microphone meanwhile
            val after = runCatching { r.activeMicrophones }.getOrDefault(emptyList())
            val same = after.isEmpty() || after.map { it.id }.toSet() == active.map { it.id }.toSet()
            if (!same) who = "сначала ${names(active).ifEmpty { "неизвестно какой" }}, в конце ${names(after)}"
            return Got(level(db), bytes / 2.0 / AudioInput.RATE, chosen && same, who, if (chosen && same) way(index) else null, r.sampleRate)
        } finally {
            runCatching { r.stop() }; r.release()
        }
    }

    /** The microphone by its own device, then with the direction too, then as one channel of all; else what Android gives. */
    private fun record(am: AudioManager, mic: MicrophoneInfo, count: Int, source: Int, file: File): Got? {
        val device = devices(am).let { d -> d.firstOrNull { it.address == mic.address } ?: d.firstOrNull() }
        val back = describe(mic).place == Place.BACK
        fun mono(direction: Boolean) = open(source, 1)?.also { r ->
            device?.let { r.setPreferredDevice(it) }
            if (direction) r.setPreferredMicrophoneDirection(if (back) MicrophoneDirection.MIC_DIRECTION_AWAY_FROM_USER else MicrophoneDirection.MIC_DIRECTION_TOWARDS_USER)
        }
        val byDevice = { _: Int -> MicWay.Device(device?.address ?: mic.address) }
        mono(false)?.let { r -> attempt(r, mic, 1, byDevice, file) { it } }?.let { return it }
        if (asked) return null
        mono(true)?.let { r -> attempt(r, mic, 1, { null }, file) { it } }?.let { return it }
        for (n in listOf(count, 3, 2, 4).distinct().filter { it in 2..4 }) {
            if (asked) return null
            open(source, n)?.let { r -> attempt(r, mic, n, { MicWay.Channel(it, n) }, file) { it } }?.let { return it }
        }
        if (asked) return null
        return mono(false)?.let { r -> attempt(r, mic, 1, { null }, file) { true } }
    }

    /** «⏺ Записать» of one line: records until [stop]. [onBack] gets the way to the back microphone, "" when Android refused it. */
    fun start(context: Context, mic: Mic, mode: Mode, onBack: (String) -> Unit) {
        if (busy != null) return
        val app = context.applicationContext; val am = app.getSystemService(AudioManager::class.java)
        stopPlaying(); line = ""; asked = false; busy = Busy(mic.id, mode)
        thread(name = "mic-check") {
            val dir = dir(app); val at = Date(); val file = File(dir, name(mic, mode, at))
            val raw = mode == Mode.RAW && am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
            val source = if (raw) "UNPROCESSED" else "VOICE_RECOGNITION"
            var take: Take? = null; var error = ""
            try {
                dir.mkdirs()
                val list = builtIn(am); val m = list.firstOrNull { it.id == mic.id } ?: error("Android больше не показывает этот микрофон")
                val g = record(am, m, list.size, if (raw) MediaRecorder.AudioSource.UNPROCESSED else MediaRecorder.AudioSource.VOICE_RECOGNITION, file)
                if (g == null || g.seconds == 0.0) { file.delete(); if (!asked) error = "микрофон не открылся" }
                else {
                    val t = Take(mic, mode, source, g.chosen, g.who, g.level, file, seconds = g.seconds); take = t
                    val text = write(t, at, g.rate)
                    File(dir, LOG).appendText(text + "\n")
                    Trace.event("mic_check", "take" to JSONObject(text), "way" to g.way?.save())
                    if (mode == Mode.USUAL && mic.place == Place.BACK) ui { onBack(g.way?.save() ?: "") }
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
    @Volatile var choice = Listen.USUAL
    @Volatile var backWay: MicWay? = null

    fun open(am: AudioManager): AudioInput? {
        val c = choice
        if (c == Listen.BACK) (backWay as? MicWay.Channel)?.let { w ->
            ChannelInput.open(w)?.let { return it }
            Trace.event("listen", "choice" to c.key, "way" to w.save(), "ok" to false)
        }
        return MicInput(am, c, (backWay as? MicWay.Device)?.address).takeIf { it.ok }
    }
}

/** One microphone as a channel of all of them, 48 kHz made 16 kHz. */
class ChannelInput private constructor(private val r: AudioRecord, private val way: MicWay.Channel) : AudioInput {
    override val label = "${Listen.BACK.sign} задний микрофон, канал ${way.index + 1} из ${way.of}"
    override val silenced = false
    private val k = r.sampleRate / AudioInput.RATE
    private val buf = ShortArray(AudioInput.RATE / 10 * k * way.of)
    private var closed = false

    override fun read(out: ShortArray): Int {
        val want = minOf(buf.size, out.size * k * way.of); var n = 0
        while (n < want) { val got = r.read(buf, n, want - n); if (got <= 0) return 0; n += got }
        val x = MicCheck.down(if (want == buf.size) buf else buf.copyOf(want), way.of, way.index, k)
        x.copyInto(out); return x.size
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { r.stop() }; r.release()
    }

    companion object {
        fun open(w: MicWay.Channel): ChannelInput? {
            val r = MicCheck.open(MediaRecorder.AudioSource.VOICE_RECOGNITION, w.of) ?: return null
            r.startRecording()
            if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) { r.release(); return null }
            Trace.event("listen", "choice" to Listen.BACK.key, "way" to w.save(), "ok" to true)
            return ChannelInput(r, w)
        }
    }
}
