package app.tirgumlive

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.FrameMetrics
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.tirgumlive.live.LiveSettings
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * Whole sessions on the phone, screen and all, with a recording in place of the microphone (bench/clean.wav, or `-e tape NAME`, of the app's external
 * folder, 16 kHz mono): what the user waits for, how far the audio falls behind, the processor by threads, memory, frames.
 * Results: bench/<name>.json and the journal in logs/. Build and install by hand, never with connectedAndroidTest (it takes
 * every phone attached and removes the app):
 *   ./gradlew assembleRelease assembleReleaseAndroidTest -Pbench -PdebugSigned -PidSuffix=.trial
 *   adb shell am instrument -w -e class app.tirgumlive.SessionBench#run -e plan "fast:120,exact:120,exact-fast:60+60" <id>.trial.test/androidx.test.runner.AndroidJUnitRunner
 * (-e set "pause=3.0,deadline=3.0,threads=4" to compare the settings.) A plan's item: modes joined by «-», seconds of each joined by «+».
 */
@RunWith(AndroidJUnit4::class)
class SessionBench {
    private val main = Handler(Looper.getMainLooper())
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.getExternalFilesDir(null), "bench").apply { mkdirs() }
    private fun ui(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    /** A recording at the speed of speech; [behind]: seconds of sound that wait when the session asks for the next 100 ms. */
    private class Tape(private val pcm: ShortArray, private var at: Int) : AudioInput {
        override val label = "tape"
        override val silenced = false
        private val began = SystemClock.elapsedRealtime()
        private val from = at
        val behind = CopyOnWriteArrayList<Double>()
        override fun read(out: ShortArray): Int {
            for (i in out.indices) out[i] = pcm[(at + i) % pcm.size]
            at += out.size
            val wait = (at - from) * 1000L / AudioInput.RATE - (SystemClock.elapsedRealtime() - began)
            behind += (-wait).coerceAtLeast(0) / 1000.0
            if (wait > 0) Thread.sleep(wait)
            return out.size
        }
        override fun close() {}
    }

    @Test fun run() {
        val args = InstrumentationRegistry.getArguments()
        val wav = File(dir, (InstrumentationRegistry.getArguments().getString("tape") ?: "clean") + ".wav")
        assumeTrue("no $wav", wav.isFile)
        val b = wav.readBytes()
        val pcm = ShortArray((b.size - 44) / 2) { ((b[44 + 2 * it].toInt() and 255) or (b[45 + 2 * it].toInt() shl 8)).toShort() }
        val frames = CopyOnWriteArrayList<Double>()
        val frameThread = HandlerThread("bench-frames").apply { start() }
        (context.applicationContext as Application).registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(a: Activity, s: Bundle?) {
                a.window.addOnFrameMetricsAvailableListener({ _, m, _ -> frames += m.getMetric(FrameMetrics.TOTAL_DURATION) / 1e6 }, Handler(frameThread.looper))
                a.setTurnScreenOn(true)
                hold(a)
                App.core.listeners += { hold(a) }
            }
            /** In front for the whole measurement: a screen that went dark gives the process fewer and slower cores. */
            private fun hold(a: Activity) {
                a.setShowWhenLocked(true)
                a.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            override fun onActivityPostResumed(a: Activity) = hold(a)
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, s: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val core = App.core
        ui { core.setPref("journal", "true"); core.state.route = "home" }
        val end = SystemClock.elapsedRealtime() + 60_000
        while (!PhoneModels.isLoaded && SystemClock.elapsedRealtime() < end) Thread.sleep(200)
        check(PhoneModels.isLoaded) { PhoneModels.error }
        set(args.getString("set"))
        for (item in (args.getString("plan") ?: "fast:60").split(',')) {
            val (name, times) = item.split(':')
            val r = session(core, pcm, name.split('-').zip(times.split('+').map { it.toInt() }), frames)
            File(dir, "$name.json").writeText(r.toString())
            Thread.sleep(5000)
        }
    }

    private fun set(values: String?) = values?.split(',')?.map { it.split('=') }?.forEach { (k, v) ->
        when (k) {
            "pause" -> LiveSettings.meetingPause = v.toDouble()
            "deadline" -> LiveSettings.deadline = v.toDouble()
            "threads" -> LiveSettings.exactThreads = v.toInt()
            else -> error(k)
        }
    }

    /** The whole recording as fast as the phone can, once for each of `-e pauses 3.0,1.0`: the words heard, to count the errors on. */
    @Test fun words() {
        val pauses = InstrumentationRegistry.getArguments().getString("pauses")?.split(',').orEmpty()
        val wav = File(dir, (InstrumentationRegistry.getArguments().getString("tape") ?: "clean") + ".wav")
        assumeTrue("no pauses or no $wav", pauses.isNotEmpty() && wav.isFile)
        val b = wav.readBytes()
        val models = checkNotNull(PhoneModels.get(context)) { PhoneModels.error }
        for (pause in pauses) {
            LiveSettings.meetingPause = pause.toDouble()
            val heard = java.util.concurrent.ConcurrentSkipListMap<Int, String>()
            val engine = PhoneEngine(models, call = false, out = object : PhoneEngine.Out {
                override fun partial(he: String, ru: String) {}
                override fun draft(id: Int, he: String, ru: String, doubt: app.tirgumlive.live.Doubt) { heard[id] = he }
                override fun settled(id: Int) {}
                override fun final(id: Int, he: String, ru: String, latencyS: Double, doubt: app.tirgumlive.live.Doubt) { heard[id] = he }
                override fun gender(g: String, why: String) {}
            })
            for (at in 0 until (b.size - 44) / 2 - 1600 step 1600)
                engine.audio(FloatArray(1600) { i -> ((b[44 + 2 * (at + i)].toInt() and 255) or (b[45 + 2 * (at + i)].toInt() shl 8)).toShort() / 32768f })
            Thread.sleep(3000)
            engine.close()
            File(dir, "words-${wav.nameWithoutExtension}-$pause.txt").writeText(heard.values.joinToString("\n"))
        }
    }

    private fun session(core: Core, pcm: ShortArray, plan: List<Pair<String, Int>>, frames: MutableList<Double>): JSONObject {
        val pm = context.getSystemService(PowerManager::class.java)
        lateinit var tape: Tape
        ListenInput.replay = { Tape(pcm, 0).also { tape = it } }
        if (plan[0].first == "idle") return JSONObject().put("parts", JSONArray().put(part(core, "idle", plan[0].second, frames, pm) { emptyList() }))
        ui { core.state.exactOffered = true; core.setPref("phone_mode", plan[0].first); core.startMic() }
        val t0 = SystemClock.elapsedRealtime()
        while (MacLink.conn != MacLink.Conn.ONLINE || plan[0].first == "exact" && !GemmaMt.loaded) { Thread.sleep(100); check(SystemClock.elapsedRealtime() - t0 < 60_000) { "no start: ${MacLink.detail} ${GemmaMt.error}" } }
        val out = JSONObject().put("start_ms", SystemClock.elapsedRealtime() - t0)
        val parts = JSONArray()
        for ((i, p) in plan.withIndex()) {
            if (i > 0) ui { core.setPref("phone_mode", p.first) }
            parts.put(part(core, p.first, p.second, frames, pm) { tape.behind })
        }
        // the phrase that is open when the session is stopped has to be in its history
        ui { out.put("open_at_stop", MacLink.partial).put("lines_at_stop", MacLink.lines.size); core.stopSession() }
        Thread.sleep(3000)
        ui { core.state.history.firstOrNull()?.lines?.let { l -> out.put("lines_saved", l.size).put("last_saved", l.lastOrNull()?.let { "${it.he} | ${it.ru} | ${it.final}" }) } }
        return out.put("parts", parts).put("rss_after_mb", rss()).put("gemma_after", GemmaMt.loaded)
    }

    private fun rss() = File("/proc/self/statm").readText().split(' ')[1].toLong() * android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE) / 1048576

    /** Processor time by the names of threads, ms. */
    private fun cpu(): Map<String, Long> = File("/proc/self/task").listFiles().orEmpty().mapNotNull { t ->
        runCatching {
            val s = File(t, "stat").readText()
            val f = s.substringAfterLast(") ").split(' ')
            s.substringAfter('(').substringBeforeLast(')') to (f[11].toLong() + f[12].toLong()) * 10
        }.getOrNull()
    }.groupBy({ it.first.replace(Regex("[\\d_:-]+$"), "") }, { it.second }).mapValues { it.value.sum() }

    private fun part(core: Core, mode: String, seconds: Int, frames: MutableList<Double>, pm: PowerManager, behind: () -> List<Double>): JSONObject {
        val began = SystemClock.elapsedRealtime()
        val until = began + seconds * 1000L
        // the main thread: how late a message is taken
        val stalls = CopyOnWriteArrayList<Double>()
        val beat = object : Runnable {
            var due = SystemClock.uptimeMillis()
            override fun run() {
                stalls += (SystemClock.uptimeMillis() - due).toDouble()
                if (SystemClock.elapsedRealtime() < until) { due = SystemClock.uptimeMillis() + 20; main.postDelayed(this, 20) }
            }
        }
        main.post { beat.due = SystemClock.uptimeMillis(); beat.run() }
        val firstFrame = frames.size
        val firstBehind = behind().size
        val old = ArrayList<Int>().also { l -> ui { l += MacLink.lines.filter { it.final }.map { it.id } } }
        val cpu0 = cpu()
        val total0 = android.os.Process.getElapsedCpuTime()
        val gc0 = Debug.getRuntimeStat("art.gc.gc-count")
        val rssAt = JSONArray(); val open = JSONArray(); val heat = JSONArray()
        while (SystemClock.elapsedRealtime() < until) {
            Thread.sleep(5000)
            rssAt.put(rss()); heat.put(pm.currentThermalStatus)
            ui { open.put(MacLink.lines.count { !it.final }) }
        }
        val wall = (SystemClock.elapsedRealtime() - began).toDouble()
        val cpu1 = cpu()
        val lat = ArrayList<Double>()
        ui { MacLink.lines.filter { it.final && it.id !in old }.mapNotNullTo(lat) { it.latencyS } }
        val said = JSONArray()
        ui { MacLink.lines.filter { it.id !in old }.forEach { said.put(JSONArray().put(it.id).put(it.he).put(it.ru)) } }
        val b = behind().let { it.subList(minOf(firstBehind, it.size), it.size).toList() }
        val pssMs = SystemClock.elapsedRealtime()
        val pss = Debug.getPss() / 1024
        return JSONObject().put("mode", mode).put("seconds", wall / 1000).put("finals", lat.size)
            .put("latency_s", stats(lat)).put("words_ms", JSONObject(listOf(SessionStats.Stage.SEEN, SessionStats.Stage.READ, SessionStats.Stage.HEARD).associate { s ->
                s.name.lowercase() to SessionStats.of(s)?.let { "${it.median.toInt()}/${it.p90.toInt()} n=${it.count}" } })).put("latency_all", JSONArray(lat.map { Math.round(it * 100) / 100.0 }))
            .put("audio_behind_s", stats(b)).put("behind_end_s", b.lastOrNull() ?: 0.0)
            .put("main_late_ms", stats(stalls)).put("main_over_100ms", stalls.count { it > 100 })
            .put("frame_ms", stats(frames.drop(firstFrame))).put("frames", frames.size - firstFrame)
            .put("cpu_pct", (android.os.Process.getElapsedCpuTime() - total0) / wall * 100)
            .put("cpu_threads_pct", JSONObject(cpu1.mapValues { (k, v) -> Math.round((v - (cpu0[k] ?: 0)) / wall * 1000) / 10.0 }.filter { it.value >= .3 }.toList().sortedByDescending { it.second }.toMap()))
            .put("gc", Debug.getRuntimeStat("art.gc.gc-count").toLong() - gc0.toLong())
            .put("rss_mb", rssAt).put("pss_mb", pss).put("pss_took_ms", SystemClock.elapsedRealtime() - pssMs)
            .put("drafts_open", open).put("thermal", heat).put("gemma", GemmaMt.loaded).put("in_front", core.activityVisible).put("lines", said)
    }

    private fun stats(x: List<Double>): JSONObject {
        val s = x.sorted()
        fun q(p: Double) = if (s.isEmpty()) JSONObject.NULL else Math.round(s[((s.size - 1) * p).toInt()] * 1000) / 1000.0
        return JSONObject().put("p50", q(.5)).put("p90", q(.9)).put("p99", q(.99)).put("max", q(1.0))
    }
}
