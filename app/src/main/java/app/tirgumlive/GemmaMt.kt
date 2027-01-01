package app.tirgumlive

import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ExperimentalApi
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.SpeculativeDecodingConfig
import com.google.ai.edge.litertlm.SpeculativeDecodingMode
import com.google.ai.edge.litertlm.ThinkingConfig
import app.tirgumlive.live.LiveSettings
import java.io.File

/**
 * The model of «Точный»: Gemma 4 E4B (Apache-2.0) on LiteRT-LM, on the processor, downloaded ([LangPacks.EXACT]). It takes
 * about 3.5 GB of memory, so it is loaded when a session begins and freed when it ends, and only where the phone has
 * [MIN_RAM].
 */
@OptIn(ExperimentalApi::class)
object GemmaMt : PhraseModel {
    /** A phone sold as 12 GB reports a little over 11. */
    const val MIN_RAM = 10_500_000_000L

    private var engine: Engine? = null
    @Volatile private var talk: Conversation? = null
    /** The model is in memory. */
    @Volatile var loaded = false; private set
    @Volatile var error = ""; private set

    fun enoughRam(context: Context): Boolean = ActivityManager.MemoryInfo().also {
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(it)
    }.totalMem >= MIN_RAM

    /** A session in «Точный» runs. A load takes seconds, and the user may have gone back to «Быстрый» by its end. */
    @Volatile private var wanted = false

    /** Loads the model, or frees its memory; not on the main thread. False when it is wanted and did not load. */
    fun want(context: Context, on: Boolean): Boolean {
        wanted = on
        if (!on) cancel()
        synchronized(this) {
            if (!wanted) { unload(); return true }
            return load(context)
        }
    }

    private fun load(context: Context): Boolean {
        if (engine != null) return true
        val store = ModelStore(context)
        if (!store.isReady(LangPacks.EXACT) || !enoughRam(context)) return false
        val t0 = SystemClock.elapsedRealtime()
        return runCatching {
            val e = Engine(EngineConfig(modelPath = store.file(LangPacks.EXACT.files.first()).path, backend = Backend.CPU(LiveSettings.exactThreads),
                maxNumTokens = 640, cacheDir = File(context.cacheDir, "gemma").apply { mkdirs() }.path,
                // the model's own drafter: the same text, on a Mac's processor in two thirds of the time; only while it is faster
                speculativeDecodingConfig = SpeculativeDecodingConfig(SpeculativeDecodingMode.ADAPTIVE)))
            try { e.initialize() } catch (x: Throwable) { runCatching { e.close() }; throw x }
            engine = e; loaded = true; error = ""
        }.onSuccess { SessionStats.loads["gemma"] = SystemClock.elapsedRealtime() - t0; Trace.event("gemma", "load_ms" to SystemClock.elapsedRealtime() - t0) }
            .onFailure { error = it.message ?: it.javaClass.simpleName; Trace.error("gemma", it) }.isSuccess
    }

    @Synchronized
    override fun translate(prompt: String, maxTokens: Int): String? {
        val e = engine ?: return null
        val quiet = ThinkingConfig(false, 0)
        val c = e.createConversation(ConversationConfig(samplerConfig = SamplerConfig(1, 1.0, 0.0, 0), thinkingConfig = quiet, maxOutputToken = maxTokens))
        talk = c
        return try { c.sendMessage(prompt, thinkingConfig = quiet, maxOutputToken = maxTokens).toString() } finally { talk = null; c.close() }
    }

    override fun cancel() { runCatching { talk?.cancelProcess() } }

    private fun unload() {
        if (engine == null) return
        loaded = false
        runCatching { engine?.close() }
        engine = null
        Trace.event("gemma", "freed" to true)
    }
}
