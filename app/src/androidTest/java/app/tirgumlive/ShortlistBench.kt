package app.tirgumlive

import android.content.Intent
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.tirgumlive.live.LiveSettings
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * What the whole Russian vocabulary costs: every line of bench/he.txt (the app's external folder) from Hebrew to Russian with
 * lex.bin for en→ru and without it, in turns, the app in front. Result: bench/shortlist.json. By hand, as [SessionBench].
 */
@RunWith(AndroidJUnit4::class)
class ShortlistBench {
    @Test fun run() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.getExternalFilesDir(null), "bench")
        val lines = File(dir, "he.txt").takeIf { it.isFile }?.readLines()?.filter { it.isNotBlank() }.orEmpty()
        val dirs = ModelStore(context).dirs()
        assumeTrue("no $dir/he.txt or no models", lines.isNotEmpty() && dirs.size == 2)
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        Thread.sleep(3000)
        val heen = NativeBergamot.load(BergamotEngine.config(dirs.getValue("heen")))
        val enru = listOf(true, false).map { NativeBergamot.load(BergamotEngine.config(dirs.getValue("enru"), shortlist = it)) }
        NativeBergamot.setThreads(LiveSettings.mtThreads)
        for (m in enru) repeat(3) { NativeBergamot.translate(heen, m, lines[0]) }
        val out = JSONArray()
        for ((i, line) in lines.withIndex()) {
            val o = JSONObject().put("he", line)
            for (k in if (i % 2 == 0) listOf(0, 1) else listOf(1, 0)) {
                val t = SystemClock.elapsedRealtimeNanos()
                val ru = NativeBergamot.translate(heen, enru[k], line)
                o.put(if (k == 0) "ms_list" else "ms_full", (SystemClock.elapsedRealtimeNanos() - t) / 1e6).put(if (k == 0) "ru_list" else "ru_full", ru)
            }
            out.put(o)
        }
        File(dir, "shortlist.json").writeText(JSONObject().put("threads", LiveSettings.mtThreads).put("lines", out).toString())
        for (m in enru + heen) NativeBergamot.free(m)
    }
}
