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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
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
 * «Проверить микрофоны» (0.56.0): each built-in microphone records 5 s twice, without processing and as the app records,
 * and the screen says how far the speech rises over the background. Android may not give the microphone asked for, so what
 * recorded is read back ([AudioRecord.getActiveMicrophones]) and said as it is. The recordings stay in the app's
 * no-backup folder, the next check replaces them.
 */
object MicCheck {
    enum class Mode(val title: String) { RAW("Без обработки"), USUAL("Как в Тиргуме") }

    /** A microphone as Android describes it. */
    data class Mic(val id: Int, val place: Place, val android: String)

    enum class Place(val sign: String, val title: String) {
        BOTTOM("⬇", "Нижний, у зарядки"), TOP("⬆", "Верхний, у селфи-камеры"), BACK("📷", "Задний, у блока камер"),
        UNKNOWN("？", "Место неизвестно"),
    }

    data class Take(val mic: Mic, val mode: Mode, val source: String, val chosen: Boolean, val who: String,
                    val level: Level?, val file: File?, val error: String = "")

    /** Loud tenth against quiet tenth of the recording, dBFS. */
    data class Level(val speech: Double, val floor: Double) { val over get() = speech - floor }

    val mics = mutableStateListOf<Mic>()
    val takes = mutableStateListOf<Take>()
    var line by mutableStateOf(""); private set
    var running by mutableStateOf(false); private set
    var playing by mutableStateOf<File?>(null); private set

    const val SECONDS = 5
    private const val SETTLE = 3                          // chunks of 100 ms before Android is asked who records, not kept
    private val main = Handler(Looper.getMainLooper())
    private fun ui(block: () -> Unit) { main.post(block) }
    @Volatile private var run = 0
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
    }

    // ---------------------------------------------------------------- the levels

    /** The speech over the background: the 90th and the 10th percentile of the 100 ms levels; null when too short. */
    fun level(x: ShortArray, rate: Int = AudioInput.RATE): Level? {
        val n = rate / 10
        val db = (0 until x.size / n).map { i ->
            var s = 0.0
            for (k in i * n until (i + 1) * n) s += x[k].toDouble() * x[k]
            20 * log10(sqrt(s / n) / 32768 + 1e-6)
        }.sorted()
        if (db.size < 10) return null
        return Level(db[(db.size * 9) / 10], db[db.size / 10])
    }

    // ---------------------------------------------------------------- recording

    private class Got(val x: ShortArray, val chosen: Boolean, val who: String, val way: MicWay?)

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

    /** One way to the microphone: opened, left to settle, asked who records; then kept for 5 s if [keep] says so. */
    private fun attempt(r: AudioRecord, mic: MicrophoneInfo, channels: Int, way: (Int) -> MicWay?, mine: Int, keep: (Boolean) -> Boolean): Got? {
        try {
            r.startRecording()
            repeat(SETTLE) { chunk(r, channels, 0) ?: return null }
            val active = runCatching { r.activeMicrophones }.getOrDefault(emptyList())
            // a channel of its own: the one Android maps to this microphone; alone in a mono record: only it is active
            val index = if (channels == 1) 0 else active.firstOrNull { it.id == mic.id }?.channelMapping
                ?.firstOrNull { it.second == MicrophoneInfo.CHANNEL_MAPPING_DIRECT && it.first in 0 until channels }?.first ?: -1
            val chosen = if (channels == 1) active.isNotEmpty() && active.all { it.id == mic.id } else index >= 0
            if (!keep(chosen)) return null
            val who = if (active.isEmpty()) "Android не сказал, какой микрофон писал"
                else if (channels > 1 && chosen) "канал ${index + 1} из $channels"
                else active.joinToString(", ") { describe(it).place.title.lowercase() }
            val all = ArrayList<ShortArray>()
            for (i in 0 until SECONDS * 10) { if (mine != run) return null; all += chunk(r, channels, maxOf(index, 0)) ?: break }
            val x = ShortArray(all.sumOf { it.size }); var at = 0
            for (c in all) { c.copyInto(x, at); at += c.size }
            return Got(x, chosen, who, if (chosen) way(index) else null)
        } finally {
            runCatching { r.stop() }; r.release()
        }
    }

    /** The microphone by its own device, then with the direction too, then as one channel of all; else what Android gives. */
    private fun record(am: AudioManager, mic: MicrophoneInfo, count: Int, source: Int, mine: Int): Got? {
        val device = devices(am).let { d -> d.firstOrNull { it.address == mic.address } ?: d.firstOrNull() }
        val back = describe(mic).place == Place.BACK
        fun mono(direction: Boolean) = open(source, 1)?.also { r ->
            device?.let { r.setPreferredDevice(it) }
            if (direction) r.setPreferredMicrophoneDirection(if (back) MicrophoneDirection.MIC_DIRECTION_AWAY_FROM_USER else MicrophoneDirection.MIC_DIRECTION_TOWARDS_USER)
        }
        val byDevice = { _: Int -> MicWay.Device(device?.address ?: mic.address) }
        mono(false)?.let { r -> attempt(r, mic, 1, byDevice, mine) { it } }?.let { return it }
        if (mine != run) return null
        mono(true)?.let { r -> attempt(r, mic, 1, { null }, mine) { it } }?.let { return it }
        for (n in listOf(count, 3, 2, 4).distinct().filter { it in 2..4 }) {
            if (mine != run) return null
            open(source, n)?.let { r -> attempt(r, mic, n, { MicWay.Channel(it, n) }, mine) { it } }?.let { return it }
        }
        if (mine != run) return null
        return mono(false)?.let { r -> attempt(r, mic, 1, { null }, mine) { true } }
    }

    fun start(context: Context, onBack: (String) -> Unit) {
        if (running) return
        val app = context.applicationContext; val am = app.getSystemService(AudioManager::class.java)
        stopPlaying(); look(app); takes.clear(); running = true; val mine = ++run
        thread(name = "mic-check") {
            val dir = File(app.noBackupFilesDir, "mic_check").apply { deleteRecursively(); mkdirs() }
            val raw = am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
            val list = builtIn(am); var backWay: MicWay? = null
            try {
                for ((i, m) in list.withIndex()) for (mode in Mode.entries) {
                    if (mine != run) return@thread
                    val mic = describe(m)
                    ui { if (mine == run) line = "● Пишу ${i + 1} из ${list.size}: ${mic.place.title.lowercase()}, ${mode.title.lowercase()}" }
                    val source = if (mode == Mode.RAW && raw) MediaRecorder.AudioSource.UNPROCESSED else MediaRecorder.AudioSource.VOICE_RECOGNITION
                    val name = if (source == MediaRecorder.AudioSource.UNPROCESSED) "UNPROCESSED" else "VOICE_RECOGNITION"
                    val got = runCatching { record(am, m, list.size, source, mine) }
                    if (mine != run) return@thread
                    val g = got.getOrNull()
                    val take = if (g == null) Take(mic, mode, name, false, "", null, null, got.exceptionOrNull()?.message ?: "микрофон не открылся")
                        else {
                            val f = File(dir, "mic${m.id}-${mode.name.lowercase()}.pcm")
                            f.writeBytes(ByteBuffer.allocate(g.x.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply { asShortBuffer().put(g.x) }.array())
                            if (mode == Mode.USUAL && mic.place == Place.BACK && g.chosen) backWay = g.way
                            Take(mic, mode, name, g.chosen, g.who, level(g.x), f)
                        }
                    Trace.event("mic_check", "mic" to mic.android, "place" to mic.place.name, "source" to name, "chosen" to take.chosen,
                        "who" to take.who, "way" to g?.way?.save(), "speech_db" to take.level?.speech, "floor_db" to take.level?.floor, "error" to take.error.ifEmpty { null })
                    ui { if (mine == run) takes += take }
                }
                ui { if (mine == run) { line = if (list.isEmpty()) "Android не показал ни одного встроенного микрофона" else "✓ Готово"; onBack(backWay?.save() ?: "") } }
            } catch (e: Throwable) {
                Trace.error("mic_check", e)
                ui { if (mine == run) line = "✕ Проверка остановилась: ${e.message}" }
            } finally {
                ui { if (mine == run) running = false }
            }
        }
    }

    /** Stops the check and the playing: «Стоп», leaving the screen, or a session that starts. */
    fun stop() {
        stopPlaying()
        if (!running) return
        run++; running = false; line = "Остановлено"
    }

    // ---------------------------------------------------------------- playing

    /** How much louder a quiet recording is played: up to its peak at 0.9, 40 dB at most. */
    fun boost(x: ShortArray): Float {
        val peak = x.maxOfOrNull { abs(it.toInt()) } ?: 0
        return if (peak == 0) 1f else (.9f * 32767 / peak).coerceIn(1f, 100f)
    }

    fun play(f: File) {
        val same = playing == f
        stopPlaying(); if (same || running) return
        playing = f; val mine = ++play
        thread(name = "mic-check-play") {
            runCatching {
                val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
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
