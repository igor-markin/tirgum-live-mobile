package app.tirgumlive

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import app.tirgumlive.live.LiveSettings
import app.tirgumlive.ui.AppState
import app.tirgumlive.ui.CallAccessUi

/** The numbers of the phone, the app and the last session for a report: nothing said, no names, no phone numbers. */
object Diagnostics {
    private fun gb(bytes: Long) = "%.1f".format(Lang.locale, bytes / 1e9)
    private fun on(v: Boolean) = tr(if (v) R.string.diag_on else R.string.diag_off)

    fun lines(app: Context, state: AppState, store: ModelStore): List<String> = buildList {
        fun add(line: () -> String) { runCatching(line).getOrNull()?.let { add(it) } }
        add { tr(R.string.diag_app, app.packageName) }
        add { tr(R.string.diag_chip, "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}", Runtime.getRuntime().availableProcessors(), Build.SUPPORTED_ABIS.firstOrNull().orEmpty()) }
        add { tr(R.string.diag_storage, gb(store.folder.usableSpace)) }
        add {
            val b = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            tr(R.string.diag_power, b?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1, (b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10,
                app.getSystemService(PowerManager::class.java).currentThermalStatus)
        }
        add {
            val got = listOf(R.string.pack_standard to LangPacks.LIVE, R.string.mode_exact to LangPacks.EXACT.let(::listOf))
                .filter { (_, sets) -> sets.all { store.isReady(it) } }.map { (name, sets) -> tr(name) + " " + tr(R.string.diag_mb, sets.sumOf { it.size } / 1_000_000) }
            tr(R.string.diag_packs, got.joinToString().ifEmpty { tr(R.string.diag_none) })
        }
        add { tr(R.string.diag_recording, on(state.record)) }
        add {
            if (Parts.micCalls) tr(if (SpeakerCallService.on) R.string.speaker_works else R.string.speaker_off)
            else tr(R.string.diag_calls, tr(when (state.callAccess) {
                CallAccessUi.READY -> R.string.calls_ready
                CallAccessUi.STARTING -> R.string.calls_starting
                CallAccessUi.NOT_PAIRED -> R.string.calls_pair_short
                CallAccessUi.OFF -> R.string.calls_start_short
            }))
        }
        add { tr(R.string.diag_language, Lang.locale.language) }
        add { tr(R.string.diag_gain, on(LiveSettings.micGain)) }
    }

    fun session(): List<String> = buildList {
        val names = mapOf(SessionStats.Stage.SEEN to R.string.diag_seen, SessionStats.Stage.READ to R.string.diag_read, SessionStats.Stage.HEARD to R.string.diag_heard, SessionStats.Stage.DRAFT to R.string.diag_draft,
            SessionStats.Stage.FINAL to R.string.diag_final, SessionStats.Stage.EXACT to R.string.diag_exact)
        for ((stage, name) in names) SessionStats.of(stage)?.let { add(tr(name, tr(R.string.diag_times, it.median.toLong(), it.p90.toLong(), it.count))) }
        for ((side, name) in listOf(SessionStats.Side.HEARD to R.string.diag_sound_heard, SessionStats.Side.OWN to R.string.diag_sound_own))
            SessionStats.sound(side)?.let { add(tr(name, if (it.silence == 100) tr(R.string.diag_sound_none) else tr(R.string.diag_sound, it.usual, it.loud, it.silence))) }
        if (SessionStats.said + SessionStats.unsaid + SessionStats.voiceErrors > 0) add(tr(R.string.diag_voice, SessionStats.said, SessionStats.unsaid, SessionStats.voiceErrors))
        if (SessionStats.thanksDropped + SessionStats.thanksLeft > 0) add(tr(R.string.diag_thanks, SessionStats.thanksDropped, SessionStats.thanksLeft))
        if (SessionStats.peakMb > 0) {
            add(tr(R.string.diag_frames, SessionStats.slowestFrameMs, SessionStats.stalls))
            add(tr(R.string.diag_peak, SessionStats.peakMb))
            if (SessionStats.peakCpu > 0) add(tr(R.string.diag_cpu, SessionStats.cpu, SessionStats.peakCpu))
            add(tr(R.string.diag_queue, SessionStats.longestQueue))
            if (SessionStats.behindS >= 1) add(tr(R.string.diag_behind, SessionStats.behindS.toInt(), Math.round(SessionStats.lostS).toInt()))
        }
        for ((second, why) in SessionStats.exactOff) add(tr(R.string.diag_exact_off, second, when (why) {
            is ExactOff.Slow -> tr(R.string.diag_off_slow, why.missed, why.of)
            ExactOff.Memory -> tr(R.string.diag_off_memory)
            is ExactOff.Heat -> tr(R.string.diag_off_heat, why.status)
            is ExactOff.NotLoaded -> tr(R.string.diag_off_load, why.error.take(200))
        }))
        if (SessionStats.loads.isNotEmpty()) add(tr(R.string.diag_loads, SessionStats.loads.toSortedMap().entries.joinToString { "${it.key} ${it.value}" }))
    }
}
