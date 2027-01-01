package app.tirgumlive

import android.content.Context
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.tirgumlive.live.MicGain
import java.io.File
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/**
 * The speakerphone trial: every way to hear a call by the microphone, one after another in one call. First the three microphones at once
 * (the same speech, so they can be compared word for word), then each choice of [Listen] as «Слушать» opens it. Then the phone's
 * recognizer reads each recording with the gain of a session. The WAVs stay in files/speaker_modes until the next run or [delete].
 */
object SpeakerModes {
    /** One recording: 16 kHz samples; [note]: what Android really opened. */
    class Heard(val name: String, val sound: FloatArray, val silenced: Boolean = false, val note: String = "")
    /** One opening of the microphone for [seconds]; it may give several recordings. */
    class Step(val name: String, val seconds: Int, val record: () -> List<Heard>)
    data class Row(val name: String, val level: MicCheck.Level?, val text: String, val note: String, val why: String, val file: File?) {
        val words get() = text.split(' ').count { it.isNotBlank() }
    }

    const val NOTHING = "пустой звук"
    const val SILENCED = "Android дал тишину вместо микрофона"
    private const val ALL_S = 20
    private const val ONE_S = 15
    private const val CHUNK = AudioInput.RATE / 10

    val rows = mutableStateListOf<Row>()
    /** What goes on now, null when nothing does. */
    var doing by mutableStateOf<String?>(null); private set
    var line by mutableStateOf(""); private set
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var asked = false

    private fun dir(context: Context) = File(context.getExternalFilesDir(null), "speaker_modes")

    fun stop() { asked = true }

    fun delete(context: Context) {
        if (doing != null) return
        dir(context).deleteRecursively(); rows.clear(); line = ""
    }

    fun start(context: Context) {
        if (doing != null) return
        val app = context.applicationContext; val am = app.getSystemService(AudioManager::class.java)
        asked = false; rows.clear(); line = ""; doing = "Готовлюсь"
        thread(name = "speaker-modes") {
            var say = ""; var out = emptyList<Row>()
            try {
                val dir = dir(app).apply { deleteRecursively(); mkdirs() }
                Trace.event("speaker_modes", "audio_mode" to am.mode, "service" to SpeakerCallService.on, "route" to runCatching { am.communicationDevice?.type }.getOrNull())
                val models = PhoneModels.get(app)
                if (models == null) say = "Модели ещё не скачаны: запись есть, а текста не будет"
                out = run(steps(am), { if (models == null) "" else read(models, it) }, dir) { main.post { doing = it } }
                for (r in out) Trace.event("speaker_mode_row", "name" to r.name, "words" to r.words, "speech_db" to r.level?.speech?.roundToInt(),
                    "floor_db" to r.level?.floor?.roundToInt(), "note" to r.note, "why" to r.why)
                if (asked) say = "Остановлено раньше конца"
            } catch (e: Throwable) {
                say = "✕ Проверка не удалась: ${e.message ?: e}"
                Trace.error("speaker_modes", e)
            }
            main.post { rows += out; line = say; doing = null }
        }
    }

    /** Records every step first, while the call goes on, and only then recognizes. */
    fun run(steps: List<Step>, recognize: (FloatArray) -> String, dir: File? = null, tell: (String) -> Unit): List<Row> {
        val got = ArrayList<Pair<Heard, String>>()
        for ((i, s) in steps.withIndex()) {
            if (asked) break
            tell("Записываю ${i + 1} из ${steps.size}: ${s.name}, ${s.seconds} с")
            try { for (h in s.record()) got += h to (if (h.silenced) SILENCED else if (h.sound.all { it == 0f }) NOTHING else "") }
            catch (e: Throwable) { got += Heard(s.name, FloatArray(0)) to (e.message ?: e.toString()) }
        }
        return got.mapIndexed { i, (h, why) ->
            val pcm = ShortArray(h.sound.size) { (h.sound[it] * 32767).toInt().coerceIn(-32768, 32767).toShort() }
            val file = if (dir == null || pcm.isEmpty()) null else File(dir, "$i.wav").also { f -> MicCheck.Wav(f).use { it.add(pcm) } }
            val level = MicCheck.level((0..pcm.size - CHUNK step CHUNK).map { MicCheck.loud(pcm.copyOfRange(it, it + CHUNK)) })
            if (why.isEmpty()) tell("Распознаю ${i + 1} из ${got.size}")
            Row(h.name, level, if (why.isEmpty() && !asked) recognize(h.sound) else "", h.note, why, file)
        }
    }

    private fun steps(am: AudioManager) = listOf(Step("три микрофона сразу", ALL_S) { three(am) }) +
        Listen.entries.filter { it != Listen.BACK || MicCheck.back(am) != null }.map { l -> Step(l.title, ONE_S) { listOf(one(am, l)) } }

    private fun one(am: AudioManager, l: Listen): Heard {
        val inp = MicInput(am, l)
        if (!inp.ok) error("микрофон не открылся")
        try {
            val x = FloatArray(ONE_S * AudioInput.RATE); val buf = ShortArray(CHUNK); var at = 0; var silent = false
            while (at < x.size && !asked) {
                val n = inp.read(buf)
                if (n < 0) break
                for (i in 0 until minOf(n, x.size - at)) x[at + i] = buf[i] / 32768f
                at += n; silent = silent || inp.silenced
            }
            return Heard("${l.sign} ${l.title}", x.copyOf(minOf(at, x.size)), silent, inp.label)
        } finally { inp.close() }
    }

    /** The microphones as channels of one record, and the mean of them. Only VOICE_RECOGNITION is heard during a call. */
    private fun three(am: AudioManager): List<Heard> {
        val r = MicCheck.open(MediaRecorder.AudioSource.VOICE_RECOGNITION, 3) ?: error("Android не дал три канала")
        try {
            // not a headset
            am.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_MIC }?.let { r.setPreferredDevice(it) }
            r.startRecording()
            if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) error("микрофон занят")
            val k = r.sampleRate / AudioInput.RATE; val buf = ShortArray(CHUNK * k * 3)
            val all = List(3) { FloatArray(ALL_S * AudioInput.RATE) }; var at = 0; var silent = false
            val heard = HashSet<Int>()
            while (at < all[0].size && !asked && MicCheck.fill(r, buf)) {
                for (c in 0..2) MicCheck.down(buf, 3, c, k).forEachIndexed { i, v -> all[c][at + i] = v / 32768f }
                heard += MicCheck.own(buf, 3); at += CHUNK
                silent = silent || am.activeRecordingConfigurations.firstOrNull { it.clientAudioSessionId == r.audioSessionId }?.isClientSilenced == true
            }
            val cut = all.map { it.copyOf(at) }; val own = heard.sorted()
            val mean = FloatArray(at) { i -> own.sumOf { cut[it][i].toDouble() }.toFloat() / maxOf(own.size, 1) }
            return cut.mapIndexed { c, x -> if (c in heard) Heard("🎙 Микрофон ${c + 1} из 3", x, silent) else Heard("🎙 Микрофон ${c + 1} из 3", FloatArray(at), silent, "пусто или копия другого") } +
                Heard("🎙 Все вместе, среднее", mean, silent)
        } finally { runCatching { r.stop() }; r.release() }
    }

    /** As a session hears it: the same gain, the same recognizer. */
    private fun read(models: PhoneModels, sound: FloatArray): String {
        val stream = models.recognizer.createStream(""); val gain = MicGain(whenQuiet = true); val said = ArrayList<String>()
        try {
            val x = sound + FloatArray(AudioInput.RATE * 2)      // silence, for the last words to come out
            for (at in 0..x.size - CHUNK step CHUNK) {
                val b = x.copyOfRange(at, at + CHUNK)
                if (at < sound.size) gain.process(b)
                stream.acceptWaveform(b, AudioInput.RATE)
                while (models.recognizer.isReady(stream)) models.recognizer.decode(stream)
                if (models.recognizer.isEndpoint(stream)) { said += models.recognizer.getResult(stream).text; models.recognizer.reset(stream) }
            }
            said += models.recognizer.getResult(stream).text
            return said.joinToString(" ") { it.trim() }.trim()
        } finally { stream.release() }
    }
}
