package app.tirgumlive

import android.content.Intent
import android.os.Debug
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The phone mode on the phone itself: every WAV (16 kHz mono) of the app's folder `replay/` goes through [PhoneEngine] at
 * the speed of speech, and what came out goes to `replay-out.jsonl` in its private folder (adb shell run-as). The recordings are the owner's: they stay out of the
 * repository, and the test does nothing without them. The screen has to be on. Run it in a second app: ./gradlew connectedDebugAndroidTest
 * -PidSuffix=.trial (`-e fast 1`: without waiting, to look at the text only; `-e only TEXT`: the files with TEXT in their names; `-e outside 1`: the result beside
 * the recordings, for a release build, where run-as is refused; `-e ear tiny`: tinyasr, in a build with -Ptinyasr).
 */
@RunWith(AndroidJUnit4::class)
class PhoneReplayTest {
    @Test fun replay() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val args = InstrumentationRegistry.getArguments()
        val dir = File(context.getExternalFilesDir(null), "replay")
        val wavs = dir.listFiles { f -> f.name.endsWith(".wav") && (args.getString("only") ?: "") in f.name }?.sortedBy { it.name }.orEmpty()
        assumeTrue("no recordings in $dir", wavs.isNotEmpty())
        // the app in front, as in a call: without it Android gives the process fewer and slower cores
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(MainActivity.EXTRA_SCREEN, "live"))
        val store = ModelStore(context)
        assumeTrue("the standard pack is not downloaded", LangPacks.LIVE.all(store::isReady))
        app.tirgumlive.live.LiveSettings.tinyEar = args.getString("ear") == "tiny"
        val t0 = SystemClock.elapsedRealtime()
        val models = checkNotNull(PhoneModels.get(context)) { PhoneModels.error }
        val loadMs = SystemClock.elapsedRealtime() - t0
        File(if (args.getString("outside") != null) dir else context.filesDir, "replay-out.jsonl").bufferedWriter().use { w ->
            for (wav in wavs) w.write(run(models, wav, args.getString("mode") != "meeting", args.getString("fast") != null).put("load_ms", loadMs).toString() + "\n")
        }
    }

    private fun run(models: PhoneModels, wav: File, call: Boolean, fast: Boolean): JSONObject {
        Thread.currentThread().priority = Thread.MAX_PRIORITY   // as MacLink's audio thread
        val b = wav.readBytes()
        val n = (b.size - 44) / 2
        val finals = CopyOnWriteArrayList<JSONObject>()
        val genders = JSONArray()
        var drafts = 0
        val engine = PhoneEngine(models, call, out = object : PhoneEngine.Out {
            override fun partial(he: String, ru: String) { if (ru.isNotEmpty()) drafts++ }
            override fun draft(id: Int, he: String, ru: String, doubt: app.tirgumlive.live.Doubt) {}
            override fun settled(id: Int) {}
            override fun final(id: Int, he: String, ru: String, latencyS: Double, doubt: app.tirgumlive.live.Doubt) {
                finals += JSONObject().put("id", id).put("he", he).put("ru", ru).put("latency_s", latencyS)
            }
            override fun gender(g: String, why: String) { genders.put("$g $why") }
        })
        val began = SystemClock.elapsedRealtimeNanos()
        val cpu = android.os.Process.getElapsedCpuTime()
        var busy = 0L
        var worst = 0L
        var at = 0
        while (at < n + 4 * AudioInput.RATE) {   // and 4 s of quiet, for the last phrase
            val x = FloatArray(AudioInput.RATE / 10) { i ->
                val k = at + i
                if (k >= n) 0f else ((b[44 + 2 * k].toInt() and 255) or (b[45 + 2 * k].toInt() shl 8)) / 32768f
            }
            at += x.size
            if (!fast) (at * 1000L / AudioInput.RATE - (SystemClock.elapsedRealtimeNanos() - began) / 1_000_000).let { if (it > 0) Thread.sleep(it) }
            val t = SystemClock.elapsedRealtimeNanos()
            engine.audio(x)
            val took = SystemClock.elapsedRealtimeNanos() - t
            busy += took; worst = maxOf(worst, took)
        }
        Thread.sleep(1500)
        engine.close()
        return JSONObject().put("wav", wav.name).put("seconds", n.toDouble() / AudioInput.RATE).put("finals", JSONArray(finals.toList()))
            .put("genders", genders).put("drafts", drafts).put("audio_thread_share", busy / 1e9 * AudioInput.RATE / at)
            .put("worst_chunk_ms", worst / 1e6).put("cpu_s", (android.os.Process.getElapsedCpuTime() - cpu) / 1000.0)
            .put("pss_mb", Debug.getPss() / 1024).put("thanks", JSONArray(Trace.log(400).filter { " phone_thanks " in it }))
    }
}
