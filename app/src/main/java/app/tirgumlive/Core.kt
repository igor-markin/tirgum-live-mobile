package app.tirgumlive

import android.Manifest
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.mutableStateMapOf
import app.tirgumlive.live.IvrMenu
import app.tirgumlive.live.LiveSettings
import app.tirgumlive.ui.AppActions
import app.tirgumlive.ui.AppState
import app.tirgumlive.ui.CardUi
import app.tirgumlive.ui.DownloadUi
import app.tirgumlive.ui.MenuItemUi
import app.tirgumlive.ui.Offer
import app.tirgumlive.ui.SessionUi
import app.tirgumlive.ui.ImproveUi
import app.tirgumlive.ui.dropExact
import app.tirgumlive.ui.exactOn
import app.tirgumlive.ui.pressFromOverlay
import app.tirgumlive.adb.Adb
import app.tirgumlive.adb.PairingService
import app.tirgumlive.adb.PhoneSettings
import app.tirgumlive.shell.ShellLink
import app.tirgumlive.ui.CallAccessUi
import app.tirgumlive.ui.Pairing
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * The app without its screens: call and microphone sessions (the Mac hears, translates and records them,
 * [MacLink]), the answering machine's menu and the history. One per process ([TirgumApp]): the call service, the
 * panel over the dialer and the activity all use it.
 */
class Core(private val app: Application) : AppActions {
    private val main = Handler(Looper.getMainLooper())
    val state = AppState()
    private val prefs = app.getSharedPreferences("app", Context.MODE_PRIVATE)
    /** The control panel's switches, saved by 0.9.x under the activity's own preferences. */
    private val knobs = app.getSharedPreferences("MainActivity", Context.MODE_PRIVATE)
    private val audio = app.getSystemService(AudioManager::class.java)
    // up here: the first [readPrefs], in init below, already needs them (0.60.1 fell at its start)
    private val roomy by lazy { ActivityManager.MemoryInfo().also { app.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem >= ROOMY }
    private val levels = CallLevels.of(app)
    /** The translator of the phone mode, as downloaded (0.55.0). */
    private val models = ModelStore(app)
    @Volatile private var stopDownload = false
    private val nets = Nets(app)
    private val packs = PackDownload(models, nets::unmetered, nets::any, { models.folder.usableSpace }, { stopDownload })
    val calls = CallAudio(app)
    private val ruVoice: RuVoice = RuVoice(app).also { v -> if (Parts.voice) v.start { main.post { state.tick++; if (session?.kind == "call") v.warm(voiceNow()) } } }
    /** The voice from the Mac, in a call too since 0.54.0. */
    private val macVoice = MacVoice(app)
    /**
     * Phrases of this call whose voice the Mac has not sent yet; those it never sent, read by the phone; and whether it
     * missed [MAC_VOICE_MISSES] in a row, so the phone reads the rest of the call. All on the main thread.
     */
    private val awaited = HashSet<Int>()
    private val missed = HashSet<Int>()
    private var misses = 0
    private val macVoiceLost get() = misses >= MAC_VOICE_MISSES
    private fun forgetMacVoice() { awaited.clear(); missed.clear(); misses = 0 }

    init {
        ruVoice.lost = { main.post { if (state.speakRu) { speak(false); state.note = tr(R.string.voice_lost); changed() } } }
        // Telecom has no call left: the session ends too (0.53.5, 18.12 13:47: with the other side through the app the audio
        // mode stayed MODE_CALL_REDIRECT after the call, so the mode alone never said the call was over)
        CallWatch.ended = { main.post { ruVoice.hangUp(); macVoice.hangUp(); if (session?.kind == "call") callEnded() } }
        CallWatch.changed = { main.post { callsChanged() } }
    }
    val history = History(File(app.filesDir, "history"))
    private var lastCallAccess: CallAudio.State? = null
    val recordings = Recordings(File(app.filesDir, "recordings"))
    /** The recording of the session going on, and the user's own side of a call for it. */
    @Volatile private var recorder: Recorder? = null
    /** One thread for the history's files: a session's last save is never overtaken by an earlier one. */
    private val disk = java.util.concurrent.Executors.newSingleThreadExecutor()
    /** Loads and frees the model of «Точный»: one thread, so the last choice is the one that stays. */
    private val exactLoader = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "exact-load") }

    // the session
    private var session: History.Session? = null
    private val menu = IvrMenu()
    private var startedAt = 0L

    /** The activity is in front: the panel over the dialer hides. */
    @Volatile var activityVisible = false
        set(value) { field = value; if (value) keepModels() }
    /** When the standard models were needed last ([keepModels]); they are being loaded now. */
    private var neededAt = 0L
    @Volatile private var loading = false
        set(value) { field = value; changed() }
    /** Asks the activity to step back so that the dialer is in front (set by the activity). */
    var sendToBack: (() -> Unit)? = null
    /** Called on the main thread whenever the session or its screen state changed (the service listens). */
    val listeners = mutableListOf<() -> Unit>()

    init {
        Trace.init(app)
        restoreKnobs()
        state.version = BuildConfig.VERSION_NAME
        readPrefs()
        state.history.addAll(history.all())
        state.brokenTalks = history.broken.size
        if (history.broken.isNotEmpty()) Trace.event("history_broken", "count" to history.broken.size)
        refreshSounds()
        dropOldMailed()
        CallWatch.onSpeaker = { on -> MacLink.switched(); main.post { if (state.speakerOn != on) { state.speakerOn = on; changed() }; levelCall() } }
        CallWatch.onMuted = { m -> main.post { if (state.micOff != m) { state.micOff = m; changed() } } }
        refreshAll()
        main.postDelayed(object : Runnable {
            override fun run() {
                everySecond()
                main.postDelayed(this, 1000)
            }
        }, 1000)
        pressFromOverlay = { digit -> press(digit, fromApp = false) }
    }

    private fun changed() = main.post { listeners.toList().forEach { it() } }

    // ---------- readiness ----------

    fun refreshAll() {
        refreshPacks()
        state.micAllowed = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        state.callLogAllowed = app.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED
        // Android 12 has no such permission: there a switch in the phone's settings decides
        state.notificationsAllowed = app.getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()
        state.overlayAllowed = Settings.canDrawOverlays(app)
        refreshPhone()
        refreshCallAccess()
    }

    private fun refreshPhone() {
        if (!Parts.callSound) return
        state.wifiOn = PhoneSettings.wifi(app)
        state.developerHidden = PhoneSettings.developerHidden(app)
        // a paired phone, or one whose Wireless debugging answers, has them on
        state.developerOn = !state.developerHidden && PhoneSettings.developer(app) ||
            state.developerHidden && (saidDeveloper || Adb.isPaired(app))
    }
    private var saidDeveloper: Boolean
        get() = prefs.getBoolean("developer_on", false)
        set(on) = prefs.edit().putBoolean("developer_on", on).apply()

    override fun sayDeveloper(on: Boolean) {
        saidDeveloper = on
        Trace.event("pair_guide", "said_developer" to on)
        refreshPhone()
    }

    /** From [app.tirgumlive.adb.PairingService], any thread. */
    fun pairing(step: Pairing, error: String) = main.post {
        state.pairing = step
        state.pairingError = error
        refreshCallAccess()
    }

    override fun retryPairing() { state.pairing = Pairing.IDLE; state.pairingError = "" }
    override fun stopPairing() {
        if (state.pairing != Pairing.IDLE) PairingService.stop(app)
        retryPairing()
    }

    override fun guideStep(step: Int) = Trace.event("pair_guide", "step" to step, "wifi" to state.wifiOn, "developer" to state.developerOn,
        "access" to state.callAccess.name, "pairing" to state.pairing.name).also {
        if (step == 2 && state.developerHidden) thread(name = "developer-look") {
            if (Adb.discover(app, Adb.CONNECT, 4_000) != null) main.post { sayDeveloper(true) }
        }
    }

    /** The app came to the front: the user may have switched Wireless debugging on, which Android 17 does not let the app see. */
    fun tryCallSound() { if (Parts.callSound && calls.state() == CallAudio.State.OFF && state.pairing == Pairing.IDLE) calls.bind(force = true) }

    /**
     * «Звук звонка выключен — включить»: after a restart of the phone, where the app may not switch Wireless debugging on
     * by itself. Once; the user may swipe it away.
     */
    private fun tellCallSoundOff() {
        if (!Parts.callSound) return
        soundLoss.look(calls.state(), ShellLink.needsUser(app))
        val off = soundLoss.lost
        state.callSoundLost = off
        if (soundLoss.guide(activityVisible && session == null && state.lastCall == null && state.pairing == Pairing.IDLE && !inCall(audio.mode))) {
            Trace.event("call_access", "guide" to "opened by itself")
            state.route = "pair"
        }
        if (off == toldOff) return
        toldOff = off
        val nm = app.getSystemService(android.app.NotificationManager::class.java)
        if (!off) return nm.cancel(OFF_ID)
        nm.createNotificationChannel(android.app.NotificationChannel("call_sound", tr(R.string.calls_title), android.app.NotificationManager.IMPORTANCE_DEFAULT))
        nm.notify(OFF_ID, android.app.Notification.Builder(app, "call_sound").setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(tr(R.string.off_title)).setContentText(tr(R.string.off_text)).setAutoCancel(true)
            .setContentIntent(MainActivity.open(app, "pair")).build())
        Trace.event("call_access", "told_off" to true)
    }
    private var toldOff = false
    private val soundLoss = SoundLoss()
    private val OFF_ID = 7302

    private fun refreshCallAccess() {
        if (!Parts.callSound) return
        val s = calls.state()
        state.callAccess = when (s) {
            CallAudio.State.READY -> CallAccessUi.READY
            CallAudio.State.STARTING -> CallAccessUi.STARTING
            CallAudio.State.NOT_PAIRED -> CallAccessUi.NOT_PAIRED
            CallAudio.State.OFF -> CallAccessUi.OFF
        }
        state.callSoundStopped = ShellLink.stopped(app)
        state.callAccessError = calls.startError
        if (s != lastCallAccess) {
            lastCallAccess = s
            main.post { CallService.update(app) }          // paired: calls are waited for from now on
            Trace.event("call_access", "state" to s.name, "error" to calls.startError.ifEmpty { null })
        }
        // paired, but the shell process does not run (after a reboot, an update): start it when the phone lets us
        if (s == CallAudio.State.OFF) calls.bind()
    }

    override fun stopCallAccess() {
        if (session != null) return
        thread(name = "shell-stop") { ShellLink.stop(app); main.post { refreshCallAccess() } }
    }

    override fun startCallAccess() {
        calls.bind(force = true, asked = true)
        refreshCallAccess()
    }

    /**
     * The recognizer and the translator stay in memory while they may be needed at once: the app in front, a session,
     * a call. A phone with [ROOMY] memory keeps them always (0.4 GB): loading takes 3–4 s, and on 23.12 a call's first words waited for it.
     * On a smaller one they go [IDLE_MS] after that; loading them again begins when the phone rings or the app opens.
     */
    private fun keepModels() {
        if (state.place != "phone" || !state.phoneReady) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (roomy || activityVisible || MacLink.phoneSession || CallWatch.ringing || inCall(audio.mode)) {
            neededAt = now
            if (!PhoneModels.isLoaded && !loading) { loading = true; thread(name = "phone-models") { PhoneModels.get(app); loading = false } }
        } else if (PhoneModels.isLoaded && now - neededAt > IDLE_MS) thread(name = "phone-unload") { PhoneModels.unload { !MacLink.needsModels } }
    }

    private val keyguard = app.getSystemService(android.app.KeyguardManager::class.java)
    /** Is the phone locked now; the screens follow. */
    fun lookLock() { state.locked = keyguard.isKeyguardLocked }

    private fun everySecond() {
        if (activityVisible) { refreshPhone(); lookLock() }
        keepModels()
        refreshCallAccess()
        tellCallSoundOff()
        callsChanged()
        levelCall()
        state.overlayAllowed = Settings.canDrawOverlays(app)
        session?.let {
            state.elapsed = (System.currentTimeMillis() - it.startMs) / 1000
            // the other side's name or number as soon as Telecom has the call (it may come a moment after the start)
            // the phone may stop the app at any moment: what was said so far is on the disk, if talks are kept or recorded
            if ((recorder != null || state.keepTalks) && state.elapsed % 30 == 0L) { it.endMs = System.currentTimeMillis(); write(it) }
            if (it.kind == "call") CallWatch.who?.let { who -> if (state.session?.title != who) state.session = state.session?.copy(title = who) }
        }
        // «Для отладки» only: reading the memory of a process with the big model holds the main thread long enough to see
        if (state.macMode) metrics()
        state.tick++
    }

    private fun metrics() {
        val am = app.getSystemService(ActivityManager::class.java)
        val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val pss = android.os.Debug.getPss() / 1024
        // «Для отладки»: what goes to the Mac, short and technical
        state.metrics = if (!MacLink.running) "к Маку ничего не идёт" else if (MacLink.phoneSession)
            "перевод на телефоне: ${MacLink.input ?: "звук не открыт"}\nфраз: ${MacLink.lines.size}" else String.format(Locale.US,
            "к Маку: %s, %s%s\nфраз от Мака: %d%s", MacLink.input ?: "звук не открыт", MacLink.conn.name.lowercase(),
            MacLink.rttMs?.let { " · $it мс" } ?: "", MacLink.lines.size,
            if (MacLink.droppedS >= 1) String.format(Locale.US, "\nвыброшено без Мака: %.0f с", MacLink.droppedS) else "")
        val busy = listOfNotNull(state.session?.let { if (it.kind == "call") "звонок" else "микрофон" })
        state.memLine = "работает: " + (if (busy.isEmpty()) "—" else busy.joinToString(", ")) +
            String.format(Locale.US, "\nприложение %d МБ, ОЗУ свободно %.1f из %.1f ГБ", pss, mem.availMem / 1e9, mem.totalMem / 1e9)
    }

    // ---------- settings ----------

    private fun readPrefs() {
        state.lang = Lang.code(app)
        state.overlayOn = prefs.getBoolean("overlay", true)
        state.showHebrew = prefs.getBoolean("show_hebrew", true)
        // nothing is written unless the user asked for it
        state.keepTalks = prefs.getBoolean("keep_talks", false)
        state.journal = prefs.getBoolean("journal", false)
        state.record = prefs.getBoolean("record", false)
        Trace.writing = state.journal
        // the beta has no Mac: «На телефоне» is the only place, and the default of the owner's own build
        state.place = if (state.macMode) prefs.getString("place", "phone") ?: "phone" else "phone"
        state.phoneMode = prefs.getString("phone_mode", "fast") ?: "fast"
        MacLink.onPhone = state.place == "phone"
        readyPhone()
        state.listen = Listen.of(prefs.getString("listen", null)); ListenInput.choice = state.listen
        prefs.edit().remove("back_way").apply()                      // 0.56.0-0.56.2: the back microphone only after its recording
        state.voiceF = prefs.getString("voice_f", "") ?: ""
        state.voiceEngine = if (state.macMode) prefs.getString("voice_engine", "google") ?: "google" else "google"
        state.voiceM = prefs.getString("voice_m", "") ?: ""
        state.voiceRate = prefs.getString("voice_rate", "1.5") ?: "1.5"
        state.voiceVolume = prefs.getString("voice_volume", "1.0") ?: "1.0"
        prefs.edit().remove("relay_out").remove("relay_gain").remove("speak_ru").apply()      // the call through the app is gone; the voice is not kept
        mixVoice()
        askMacVoice()
        state.textSize = prefs.getString("text_size", "large") ?: "large"
    }

    private fun mixVoice() {
        ruVoice.mix = Mix(state.voiceRate.toFloatOrNull() ?: 1.5f, state.voiceVolume.toFloatOrNull() ?: 1f)
        macVoice.volume = ruVoice.mix.volume
    }

    /** The voice comes from the Mac; a session on the phone is read by the phone's voice. */
    private val macReads get() = state.voiceEngine == "blue" && !MacLink.phoneSession

    // ---------- the phone mode (0.55.0, T-790) ----------

    /** The translator is here: the models are loaded ahead, so the first phrase of a call does not wait for them. */
    private fun readyPhone() {
        state.phoneReady = LangPacks.LIVE.all { models.isReady(it) }
        state.exactReady = models.isReady(LangPacks.EXACT)
        state.exactRam = GemmaMt.enoughRam(app)
        refreshPacks()
        exactMode()
        keepModels()
    }

    /** «Точный» works where its model is here and the phone has the memory; else a session is «Быстрый». */
    private fun exactMode() {
        MacLink.exact = state.exactOn
        wantExact(MacLink.exact && MacLink.phoneSession)
    }

    /** 3.5 GB of memory, only while a session in «Точный» or «Улучшить» runs. */
    private fun wantExact(on: Boolean) {
        val improving = improver != null
        exactLoader.execute {
            if (!on && improving) return@execute               // «Улучшить» holds the model and frees it itself
            if (!GemmaMt.want(app, on)) main.post { dropExact(ExactOff.NotLoaded(GemmaMt.error)) }
        }
    }

    // ---------- «Улучшить» ----------

    /** One pass over a saved talk; [why] is set from any thread and ends it. */
    private class Improver(val id: String) { @Volatile var why: ImproveStop? = null }
    @Volatile private var improver: Improver? = null
    internal var improveModel: ImproveModel = object : ImproveModel {
        override fun load() = exactLoader.submit<Boolean> { improver != null && GemmaMt.want(app, true) && GemmaMt.loaded }.get()
        override fun translate(prompt: String, maxTokens: Int) = GemmaMt.translate(prompt, maxTokens)
        override fun cancel() = GemmaMt.cancel()
    }

    override fun improve(id: String) {
        val s = history.get(id) ?: return
        if (session != null || improver != null || !state.exactReady || !state.exactRam) return
        val all = Improve.lines(s).size
        val left = Improve.left(s)
        if (left.isEmpty()) return
        val me = Improver(id).also { improver = it }
        val polish = Improve.polish(s)
        val watch = ExactWatch()
        var checked = 0L
        s.second = Improve.MODEL
        state.improving = ImproveUi(id, all - left.size, all)
        Trace.event("improve", "id" to id, "phrases" to left.size, "of" to all)
        changed()
        CallService.update(app)
        thread(name = "improve") {
            val lock = app.getSystemService(android.os.PowerManager::class.java).newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "tirgum:improve")
            lock.acquire(6 * 3_600_000L)
            val from = SystemClock.elapsedRealtime()
            /** The user's stop, and every ten seconds the phone's memory and heat. */
            fun stop(): ImproveStop? {
                me.why?.let { return it }
                val now = SystemClock.elapsedRealtime()
                if (now - checked < ExactWatch.CHECK_MS) return null
                checked = now
                val mem = android.app.ActivityManager.MemoryInfo().also { app.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(it) }
                return when (watch.health(mem.lowMemory, app.getSystemService(android.os.PowerManager::class.java).currentThermalStatus)) {
                    is ExactOff.Heat -> ImproveStop.HEAT
                    ExactOff.Memory -> ImproveStop.MEMORY
                    else -> null
                }
            }
            var done = all - left.size
            val r = runCatching {
                Improve.run(left, improveModel, polish, ::stop) { line, ru ->
                    val n = ++done
                    main.post {
                        val i = s.lines.indexOfFirst { it.id == line.id && it.side == line.side && it.he == line.he }
                        if (i >= 0) s.lines[i] = s.lines[i].copy(ru2 = ru)
                        if (improver === me) state.improving = ImproveUi(id, n, all)
                        state.historyVersion++
                        if (n % IMPROVE_SAVE == 0) keepText(s)
                        changed()
                    }
                }
            }.onFailure { Trace.error("improve", it) }.getOrDefault(ImproveStop.FAILED)
            runCatching { lock.release() }
            val seconds = (SystemClock.elapsedRealtime() - from) / 1000.0
            Trace.event("improve", "id" to id, "seconds" to seconds, "done" to done, "of" to all, "stop" to r?.name)
            main.post {
                s.secondSeconds += seconds
                s.secondDone = Improve.left(s).isEmpty()
                keepText(s)
                if (improver === me) {
                    improver = null
                    state.improving = r?.let { ImproveUi(id, all - Improve.left(s).size, all, it) }
                    exactMode()
                }
                state.historyVersion++
                changed()
                CallService.update(app)
            }
        }
    }

    override fun stopImprove() = endImprove(ImproveStop.USER)

    /** A session, or the user, takes the phone: what is done stays, the rest waits for «Продолжить». */
    private fun endImprove(why: ImproveStop) {
        val me = improver ?: return
        me.why = why
        improver = null
        state.improving = state.improving?.copy(stop = why)
        improveModel.cancel()
        exactMode()
        changed()
        CallService.update(app)
    }

    /** The talk's text again, where it has a file: a talk that is not kept stays in memory alone. */
    private fun keepText(s: History.Session) {
        val json = s.toJson().toString()
        disk.execute { if (history.saved(s.id)) runCatching { history.save(s, json) }.onFailure { Trace.error("history_save", it) } }
    }

    /** The phone does not keep up with «Точный»: the session goes on in «Быстрый», its memory is freed, a card says so. */
    private fun dropExact(why: ExactOff) {
        if (session == null || !MacLink.exact) return
        val second = (SystemClock.elapsedRealtime() - startedAt) / 1000
        SessionStats.exactOff += second to why
        Trace.event("exact_off", "second" to second, "why" to why.toString())
        state.dropExact(tr(if (why is ExactOff.NotLoaded) R.string.exact_off_load else R.string.exact_off))
        exactMode()
        changed()
    }

    private val exactWatch = ExactWatch()
    private val exactCheck = object : Runnable {
        override fun run() {
            if (session == null) return
            if (MacLink.exact && MacLink.phoneSession) {
                val mem = android.app.ActivityManager.MemoryInfo().also { app.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(it) }
                exactWatch.health(mem.lowMemory, app.getSystemService(android.os.PowerManager::class.java).currentThermalStatus)?.let(::dropExact)
            }
            main.postDelayed(this, ExactWatch.CHECK_MS)
        }
    }

    fun refreshPacks() {
        state.standardLeft = packs.left(Pack.STANDARD)
        state.fullLeft = packs.left(Pack.FULL)
        state.freeBytes = models.folder.usableSpace
    }

    override fun downloadPack(pack: Pack, mobile: Boolean) {
        if (state.download?.running == true || packs.left(pack) == 0L && pack.sets.all { models.isReady(it) }) return
        stopDownload = false
        state.download = DownloadUi(pack, pack.size - packs.left(pack), pack.size)
        Trace.event("pack_download", "pack" to pack.name, "left" to packs.left(pack), "mobile" to mobile)
        changed()
        CallService.update(app)
        thread(name = "pack-download") {
            // the processor stays awake with the screen off; the call service keeps the process
            val lock = app.getSystemService(android.os.PowerManager::class.java).newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "tirgum:download")
            lock.acquire(6 * 3_600_000L)
            var percent = -1L
            val r = runCatching {
                packs.run(pack, mobile, checking = { main.post { state.download = state.download?.copy(checking = true) } }) { done, total ->
                    main.post {
                        state.download = DownloadUi(pack, done, total)
                        if (done * 100 / total != percent) { percent = done * 100 / total; changed() }
                    }
                }
            }
            runCatching { lock.release() }
            val problem = r.exceptionOrNull()?.let { it as? PackProblem ?: PackProblem.NoNetwork(it.message ?: it.javaClass.simpleName) }
            Trace.event("pack_download", "pack" to pack.name, "ok" to r.isSuccess, "problem" to problem?.message)
            main.post {
                state.download = problem?.let { DownloadUi(pack, pack.size - packs.left(pack), pack.size, problem = it) }
                readyPhone()
                changed()
                CallService.update(app)
            }
        }
    }

    override fun stopDownload() { stopDownload = true }

    override fun deleteExact() {
        if (session != null || improver != null || state.download?.running == true) return
        val freed = models.delete(LangPacks.EXACT)
        Trace.event("pack_delete", "bytes" to freed)
        setPref("phone_mode", "fast")
        readyPhone()
    }

    /** The Russian voice on or off, for this session. */
    private fun speak(wanted: Boolean) {
        val on = wanted && Parts.voice
        state.speakRu = on
        if (on) ruVoice.warm(voiceNow(), again = true)
        levelCall()
        if (!on) { ruVoice.stop(); macVoice.stop(); forgetMacVoice() }
        askMacVoice()
    }
    private fun voiceNow(): String? = ruVoice.voiceFor(MacLink.gender, state.voiceF, state.voiceM)
    /** While the voice reads a call, the other side is quiet and the voice loud; else the levels are as they were. */
    private fun levelCall(on: Boolean = state.speakRu && session?.kind == "call") {
        runCatching { levels.set(on) }.onFailure { Trace.error("call_levels", it) }
    }
    /** The Mac reads only while its voice is wanted: it takes the Mac's processor and 0.7 GB of its memory. */
    private fun askMacVoice() = MacLink.setBlueVoice(state.speakRu && state.voiceEngine == "blue")

    val setupWasDone: Boolean get() = prefs.getBoolean("setup_done", false)

    override fun setupDone() {
        prefs.edit().putBoolean("setup_done", true).apply()
    }

    override fun setPref(name: String, value: String) {
        Trace.event("prefs", "changed" to name, "to" to value)
        when (name) {
            "lang" -> { Lang.choose(app, value); state.lang = value; changed() }
            "overlay" -> { prefs.edit().putBoolean(name, value.toBoolean()).apply(); state.overlayOn = value.toBoolean(); changed() }
            "show_hebrew" -> { prefs.edit().putBoolean(name, value.toBoolean()).apply(); state.showHebrew = value.toBoolean() }
            "place" -> {
                // a running session stays where it began
                prefs.edit().putString(name, value).apply(); state.place = value
                MacLink.onPhone = value == "phone"
                if (value == "phone") readyPhone() else if (!MacLink.needsModels) thread(name = "phone-unload") { PhoneModels.unload { !MacLink.needsModels } }
            }
            // at once, also in a session: the next phrases get their last text from the other translator
            "phone_mode" -> { prefs.edit().putString(name, value).apply(); state.phoneMode = value; state.exactDropped = false; exactWatch.reset(); exactMode() }
            // from the next session on: a running one keeps its microphone
            "listen" -> { prefs.edit().putString(name, value).apply(); state.listen = Listen.of(value); ListenInput.choice = state.listen }
            "keep_talks" -> { prefs.edit().putBoolean(name, value.toBoolean()).apply(); state.keepTalks = value.toBoolean() }
            // from the next session on
            "record" -> { prefs.edit().putBoolean(name, value.toBoolean()).apply(); state.record = value.toBoolean() }
            "journal" -> { prefs.edit().putBoolean(name, value.toBoolean()).apply(); state.journal = value.toBoolean(); Trace.writing = state.journal }
            "text_size" -> { prefs.edit().putString(name, value).apply(); state.textSize = value }
            // this session only: never kept
            "speak_ru" -> speak(value.toBoolean())
            "voice_f" -> { prefs.edit().putString(name, value).apply(); state.voiceF = value }
            "voice_engine" -> {
                prefs.edit().putString(name, value).apply(); state.voiceEngine = value
                forgetMacVoice()
                if (value == "blue") ruVoice.stop() else macVoice.stop()
                askMacVoice()
            }
            "voice_m" -> { prefs.edit().putString(name, value).apply(); state.voiceM = value }
            "voice_rate", "voice_volume" -> {
                prefs.edit().putString(name, value).apply()
                if (name == "voice_rate") state.voiceRate = value else state.voiceVolume = value
                mixVoice()
            }
            "me_chosen" -> prefs.edit().putBoolean(name, value.toBoolean()).apply()
        }
        state.tick++
    }

    fun pref(name: String): String = when (name) {
        "me_chosen" -> prefs.getBoolean(name, false).toString()
        else -> ""
    }

    override fun knob(name: String): String = if (name in PREF_KNOBS) pref(name) else LiveSettings.snapshot()[name].toString()

    /** Writes one switch: LiveSettings, the saved value, the journal. False if LiveSettings refused it. */
    override fun setKnob(name: String, value: String): Boolean {
        if (name in PREF_KNOBS) { setPref(name, value); return true }
        val from = LiveSettings.snapshot()[name]
        if (!LiveSettings.set(name, value)) return false
        knobs.edit().putString("knob_$name", value).apply()
        Trace.event("settings", "changed" to name, "from" to from, "to" to value, "settings" to LiveSettings.snapshot())
        state.tick++
        return true
    }

    private fun restoreKnobs() {
        for (name in LiveSettings.snapshot().keys) knobs.getString("knob_$name", null)?.let { LiveSettings.set(name, it) }
        Trace.event("settings", "changed" to null, "settings" to LiveSettings.snapshot())
    }

    override fun micToggle() {
        val off = !state.micOff
        state.micOff = off
        micLine.execute {
            // the call's own mute, as the dialer's button; without Telecom, the phone's microphone mute
            val telecom = runCatching { CallWatch.setMuted(off) }.getOrDefault(false)
            if (!telecom && !Parts.callSound) {
                // the trial has no other way: the button goes back to what the call has
                main.post { state.micOff = CallWatch.muted; changed() }
                Trace.event("mic_toggle", "off" to off, "how" to "no telecom")
                return@execute
            }
            // the phone's own mute is no call's: it would outlive this one ([giveMicBack])
            if (!telecom && off) prefs.edit().putBoolean(PHONE_MUTED, true).commit()
            val how = if (telecom) "telecom" else calls.micMute(off)
            if (!telecom && !off) prefs.edit().putBoolean(PHONE_MUTED, false).commit()
            Trace.event("mic_toggle", "off" to off, "how" to how)
        }
        changed()
    }

    /** One line, so that the last press is the one that stays. */
    private val micLine = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "mic-toggle") }

    /** No call goes on: a microphone muted for the whole phone is on again, also after the app was closed in the middle of a call. */
    private fun giveMicBack() {
        if (!prefs.getBoolean(PHONE_MUTED, false) || !calls.isConnected || givingBack) return
        givingBack = true
        micLine.execute {
            val how = calls.micMute(false)
            // "mic muted false, …": the shell process says what Android has now
            if (how.startsWith("mic muted false")) prefs.edit().putBoolean(PHONE_MUTED, false).commit()
            Trace.event("mic_toggle", "off" to false, "how" to how, "why" to "no call")
            main.post { givingBack = false }
        }
    }
    private var givingBack = false

    override fun speakerToggle() {
        val on = !state.speakerOn
        MacLink.aside {
            levelCall(false)      // given back on the output they were changed on
            val ok = runCatching { CallWatch.setSpeaker(on) }.onFailure { Trace.error("speaker_toggle", it) }.getOrDefault(false)
            Trace.event("speaker_toggle", "on" to on, "ok" to ok)
            // the button changes when Telecom says the sound has moved ([CallWatch.onSpeaker])
            if (!ok) { MacLink.switched(); levelCall(); state.note = tr(R.string.speaker_no); changed() }
        }
    }

    // ---------- sessions ----------

    val sessionKind: String? get() = session?.kind

    /**
     * «Ответить с Тиргумом» was pressed for the call that rings, or «Перевести» during one: this call is translated (0.53.0; a call answered as usual is not).
     */
    @Volatile var wanted = false
        private set

    /** The trial's session has heard a phone call: it ends with the call, or the microphone would go on with the room and record it. */
    private var heardCall = false
    private val callOver = Runnable {
        if (!heardCall || CallWatch.inCall(inCall(audio.mode))) return@Runnable
        heardCall = false
        Trace.event("call_over", "watch_bound" to CallWatch.bound)
        stopSession()
    }

    /** What the floating button offers now: answer with the translation, start it, or nothing. */
    fun callsChanged() {
        // not the audio mode alone: it stays a call a moment after the end, and the button flashed «Перевести»
        val inCallNow = CallWatch.inCall(inCall(audio.mode))
        if (!CallWatch.ringing && !inCallNow) { wanted = false; giveMicBack() }
        if (viaSpeaker) {
            if (inCallNow) { main.removeCallbacks(callOver); heardCall = session != null }
            // Telecom's word is the end; the audio mode alone may flicker when the route changes
            else if (heardCall && CallWatch.bound) callOver.run()
            else if (heardCall && !main.hasCallbacks(callOver)) main.postDelayed(callOver, CALL_OVER_MS)
        }
        // the trial's first page has the call's buttons while Telecom lets the app follow the call
        val keys = viaSpeaker && CallWatch.live
        if (keys != state.callKeys) {
            if (keys) { state.micOff = CallWatch.muted; state.speakerOn = CallWatch.speaker }
            state.callKeys = keys
            Trace.event("call_keys", "on" to keys)
            changed()
        }
        val offer = when {
            session?.kind == "call" || viaSpeaker -> null
            CallWatch.ringing && !wanted -> Offer.ANSWER
            inCallNow && !wanted -> Offer.START
            else -> null
        }
        if (offer != state.offer) {
            state.offer = offer
            Trace.event("call_offer", "offer" to offer?.name, "watch_bound" to CallWatch.bound, "audio_mode" to audio.mode)
            changed()
        }
    }

    /** The floating «Ответить с Тиргумом»: answers the ringing call; its session begins when the call's audio does. */
    fun answerWithTirgum() {
        wanted = true
        val how = when {
            runCatching { CallWatch.answer() }.onFailure { Trace.error("answer", it) }.getOrDefault(false) -> "telecom call"
            answerByTelecom() -> "telecom manager"
            else -> null
        }
        Trace.event("answer", "how" to how, "watch_bound" to CallWatch.bound)
        if (how == null) {
            wanted = false
            state.note = tr(R.string.answer_failed)
        }
        if (inCall(audio.mode)) callStarted()
        callsChanged()
    }

    /** TelecomManager.acceptRingingCall: the shell grants ANSWER_PHONE_CALLS with the call's access. */
    private fun answerByTelecom(): Boolean = runCatching {
        if (app.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED) return false
        @Suppress("DEPRECATION")
        app.getSystemService(android.telecom.TelecomManager::class.java).acceptRingingCall()
        true
    }.onFailure { Trace.error("answer_telecom", it) }.getOrDefault(false)

    /** The floating «Перевести» during a call answered as usual or dialed. */
    fun translateCall() {
        wanted = true
        Trace.event("translate_call", "audio_mode" to audio.mode, "watch_live" to CallWatch.live)
        callStarted()
    }

    /** A phone call's audio started (the call service saw the audio mode change): translated only when [wanted]. */
    fun callAudio() {
        if (wanted || session?.kind == "call") callStarted()
        callsChanged()
    }

    /** Starts the call's session (the floating buttons, «Звонок» on the Mac screen). */
    fun callStarted() {
        wanted = true
        if (session?.kind == "call") return
        if (session != null) stopSession()
        // a new call begins with my microphone on, as the dialer's does
        state.micOff = false
        state.speakerOn = CallWatch.speaker
        begin("call")
        openLive()
    }

    /**
     * The call's translation screen in front at once: an incoming call once answered (the audio mode turns to a call then), an
     * outgoing one as it dials, over the lock screen too. Android lets the app start it from the background because
     * it may draw over other apps.
     */
    private fun openLive() {
        if (activityVisible) return
        val ok = runCatching {
            app.startActivity(android.content.Intent(app, MainActivity::class.java).apply {
                flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_SCREEN, "live")
            })
        }.onFailure { Trace.error("open_live", it) }.isSuccess
        Trace.event("open_live", "ok" to ok, "overlay_allowed" to Settings.canDrawOverlays(app))
    }

    /** The phone call ended. */
    fun callEnded() {
        wanted = false
        if (session?.kind == "call") stopSession()
        callsChanged()
    }

    /** The speakerphone trial, without the call's own sound: a call is heard as a talk nearby, by the microphone. */
    private val viaSpeaker get() = Parts.micCalls

    override fun startMic() {
        if (!state.micAllowed) {
            state.note = tr(R.string.need_mic)
            return
        }
        if (inCall(audio.mode) && !viaSpeaker) {
            callStarted()
            return
        }
        // Android would give silence; the first page says what to turn on
        if (inCall(audio.mode) && !SpeakerCallService.on) {
            state.note = tr(R.string.speaker_need)
            return
        }
        if (session != null) return
        begin("mic")
    }

    private fun begin(kind: String) {
        val id = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        endImprove(ImproveStop.USER)
        val s = History.Session(id, kind, System.currentTimeMillis())
        if (kind == "call") s.otherGender = MacLink.otherGender
        session = s
        // the call before this session, and what was said about it
        state.lastCall = null
        state.note = null
        startedAt = SystemClock.elapsedRealtime()
        menu.reset()
        state.cards.clear()
        state.menu.clear()
        state.elapsed = 0
        SessionStats.begin()
        exactWatch.reset(); state.exactDropped = false
        main.removeCallbacks(exactCheck); main.postDelayed(exactCheck, ExactWatch.CHECK_MS)
        state.session = SessionUi(kind, if (kind == "call") tr(R.string.call) else tr(R.string.microphone), s.startMs)
        if (state.testArmed && kind == "call") Trace.event("test_call", "armed" to true)
        CallService.update(app)
        // 0.37.0: the Mac hears and translates every session; the phone's own
        // recognizer no longer takes the call's audio, so the call's screen shows what the Mac sends
        ruVoice.reset(); macVoice.reset(); forgetMacVoice()
        // every session begins without the voice, whatever the last one had
        speak(false)
        if (kind == "call") ruVoice.warm(voiceNow(), again = true)
        if (state.record) record(s)
        MacLink.start(app, if (kind == "call") MacLink.Source.CALL else MacLink.Source.MIC, macSink(s), recorder)
        exactMode()
        Trace.event("session_begin", "id" to id, "kind" to kind, "on" to state.place)
        changed()
    }

    // ---------- the recording ----------

    private fun record(s: History.Session) {
        recorder = Recorder(recordings, s.id, stereo = s.kind == "call") { noRoom ->
            main.post { if (session === s) { state.recording = false; state.note = tr(if (noRoom) R.string.rec_no_room else R.string.rec_failed) } }
        }.also { if (s.kind == "call") uplink(it) }
        state.recording = true
        s.forSound = !state.keepTalks
        write(s)
    }

    /** The user's own side of a call: opened after the other side's, since Android gives the second stream only then. */
    private fun uplink(r: Recorder) = thread(name = "uplink") {
        val block = ShortArray(AudioInput.RATE / 10)
        var tries = 0
        while (recorder !== r && tries++ < 20) Thread.sleep(50)      // the caller has not kept it yet
        tries = 0
        while (recorder === r && tries < 10) {
            val own = if (MacLink.input != null) calls.openSecond() else null
            if (own == null) { if (MacLink.input != null) tries++; Thread.sleep(1000); continue }
            Trace.event("uplink", "open" to true)
            try {
                while (recorder === r) { val n = own.read(block); if (n < 0) break; SessionStats.sound(SessionStats.Side.OWN, block, n); r.right(block, n) }
            } finally { own.close() }
            if (recorder === r) { tries++; Thread.sleep(1000) }
        }
        if (recorder === r) Trace.event("uplink", "open" to false, "why" to calls.lastError)
    }

    private fun refreshSounds() { val now = recordings.all(); state.sounds.keys.retainAll(now.keys); state.sounds.putAll(now) }

    /** Writes the session's text as it is now. */
    private fun write(s: History.Session) {
        val json = s.toJson().toString()
        disk.execute {
            runCatching { history.save(s, json) }.onFailure {
                Trace.error("history_save", it)
                main.post { state.note = tr(R.string.talk_not_saved); changed() }
            }
        }
    }

    /** Says that something was done, and stops saying it by itself. On the main thread. */
    private fun done(text: String) {
        state.note = text; state.noteDone = text
        main.postDelayed({ if (state.note == text) state.note = null }, 10_000)
    }

    override fun soundFile(id: String): File? = recordings.file(id)

    private fun shared(f: File): Uri = androidx.core.content.FileProvider.getUriForFile(app, "${app.packageName}.files", f)

    override fun shareSound(id: String) {
        val f = recordings.file(id) ?: return
        shareFile?.invoke(shared(f), Recordings.mime(f), tr(R.string.rec_share))
    }

    override fun saveSound(id: String) {
        val f = recordings.file(id) ?: return
        thread(name = "sound-copy") {
            val r = runCatching { Trace.copySound(f, "tirgum-$id.${f.extension}", Recordings.mime(f)) }
            r.onFailure { Trace.error("sound_copy", it) }
            main.post { r.fold({ done(tr(R.string.rec_saved, "tirgum-$id.${f.extension}")) }, { state.note = tr(R.string.file_failed, it.message.orEmpty()) }) }
        }
    }

    override fun deleteSound(id: String) {
        if (session?.id == id) return
        recordings.delete(id)
        dropMailed(id)
        // written for the recording alone: the file of its text goes too, the talk stays on the screen until the app closes
        if (history.get(id)?.forSound == true) disk.execute { history.forget(id) }
        refreshSounds()
        Trace.event("sound_delete", "id" to id)
    }

    /** The Mac's side of session `s`: its phrases become the screen's cards and the history's lines. */
    private fun macSink(s: History.Session) = object : MacLink.Sink {
        override fun final(line: MacLink.Line) {
            if (session !== s) return
            val at = (SystemClock.elapsedRealtime() - startedAt) / 1000.0 - (line.latencyS ?: 0.0)
            val side = if (s.kind == "call") "other" else "mic"
            val old = state.cards.indexOfFirst { it.id == line.id }
            val words = line.he.split(' ').filter { it.isNotBlank() }
            val card = CardUi(line.id, words, words.size, line.ru, open = false,
                at = if (old >= 0) state.cards[old].at else at.coerceAtLeast(0.0), side = side, final = true, doubt = line.doubt)
            if (old >= 0) state.cards[old] = card else addCard(card)
            // the voice changes with who is heard: loaded before it is asked for
            if (s.kind == "call") ruVoice.warm(voiceNow())
            // the other side's final translation, read to me when «Озвучка» is on
            if (state.speakRu && s.kind == "call" && macReads && !macVoiceLost) awaitVoice(s, line)
            else if (state.speakRu && s.kind == "call")
                ruVoice.say(line.id, line.ru, ruVoice.voiceFor(MacLink.gender, state.voiceF, state.voiceM), inCall = true)
            // the microphone: only into headphones,
            // never the loudspeaker, which the same microphone would hear again
            if (state.speakRu && s.kind != "call" && !macReads) {
                if (headphones()) ruVoice.say(line.id, line.ru, ruVoice.voiceFor(MacLink.gender, state.voiceF, state.voiceM), inCall = false)
                else if (state.note == null) { state.note = tr(R.string.voice_headphones); changed() }
            }
            if (menu.update(card.id, card.hebrew, card.russian, card.at, null)) {
                state.menu.clear()
                state.menu.addAll(menu.list.map { MenuItemUi(it.digit, it.label, it.hebrew, it.card == menu.lastCard) })
            }
            if (line.he.any { it.isLetterOrDigit() }) {
                val h = History.Line(line.id, side, card.at, line.he, line.ru, true, "he", line.he, doubt = line.doubt.phrase)
                val i = s.lines.indexOfFirst { it.id == line.id && it.side == side }
                if (i >= 0) s.lines[i] = h else s.lines += h
            }
        }

        override fun voice(id: Int, pcm: ByteArray, rate: Int) {
            // a call: where the call is heard (0.54.0); the microphone: into headphones only. On the socket's
            // thread: what is awaited belongs to the main one
            main.post {
                if (session !== s || !state.speakRu || state.voiceEngine != "blue") return@post
                if (s.kind == "call") {
                    awaited.remove(id)
                    if (macVoiceLost || id in missed) return@post        // too late: the phone has read it
                    misses = 0
                    macVoice.play(id, pcm, rate, inCall = true)
                }
                else if (headphones()) macVoice.play(id, pcm, rate, inCall = false)
            }
        }

        override fun exact(why: String) {
            if (session === s && MacLink.exact) exactWatch.phrase(why, SystemClock.elapsedRealtime())?.let(::dropExact)
        }

        override fun voiceFailed(id: Int) { main.post { if (session === s) missMacVoice(s, id, "the Mac could not read it") } }

        override fun draft(line: MacLink.Line) {
            if (session !== s) return
            val old = state.cards.indexOfFirst { it.id == line.id }
            if (old >= 0 && state.cards[old].final) return
            val at = (SystemClock.elapsedRealtime() - startedAt) / 1000.0
            val words = line.he.split(' ').filter { it.isNotBlank() }
            val card = CardUi(line.id, words, words.size, line.ru, open = false,
                at = if (old >= 0) state.cards[old].at else at, side = if (s.kind == "call") "other" else "mic", final = false, doubt = line.doubt)
            if (old >= 0) state.cards[old] = card else addCard(card)
            // a session stopped before the phrase's last text came keeps the draft
            if (line.he.any { it.isLetterOrDigit() }) {
                val h = History.Line(line.id, card.side, card.at, line.he, line.ru, false, "he", line.he)
                val i = s.lines.indexOfFirst { it.id == line.id && it.side == card.side }
                if (i >= 0) s.lines[i] = h else s.lines += h
            }
        }

        override fun settled(id: Int) {
            if (session !== s) return
            val old = state.cards.indexOfFirst { it.id == id }
            if (old >= 0 && !state.cards[old].final) state.cards.removeAt(old)
            s.lines.removeAll { it.id == id && !it.final }
        }

        override fun input(label: String?) {
            if (session !== s) return
            state.session = state.session?.copy(input = label)
            changed()
        }

        override fun trouble() { if (session === s) changed() }
    }

    /** The Mac will send this phrase's voice; without it in [MacVoice.LOST_MS] the phone's voice reads the phrase. */
    private fun awaitVoice(s: History.Session, line: MacLink.Line) {
        if (!MacVoice.expected(line.ru) || !awaited.add(line.id)) return
        missed.remove(line.id)
        main.postDelayed({ if (session === s) missMacVoice(s, line.id, "no voice in ${MacVoice.LOST_MS} ms") }, MacVoice.LOST_MS)
    }

    /** The Mac's voice did not come for phrase `id` of a call: silence would lose the phrase, so the phone reads it. */
    private fun missMacVoice(s: History.Session, id: Int, why: String) {
        if (!awaited.remove(id) || !state.speakRu || state.voiceEngine != "blue") return
        missed += id; misses++
        Trace.event("mac_voice_missed", "id" to id, "why" to why, "in_a_row" to misses)
        val late = if (macVoiceLost) (awaited + id).sorted().also { awaited.clear() } else listOf(id)
        if (misses == MAC_VOICE_MISSES) { state.note = "Голос Мака не приходит: читает голос телефона"; changed() }
        for (i in late) s.lines.firstOrNull { it.id == i }?.let {
            ruVoice.say(i, it.ru, ruVoice.voiceFor(MacLink.gender, state.voiceF, state.voiceM), inCall = true)
        }
    }

    /** A card in the order of the phrases: a final may come after a later phrase's draft. */
    private fun addCard(card: CardUi) {
        val at = state.cards.indexOfFirst { it.id > card.id }
        if (at >= 0) state.cards.add(at, card) else state.cards.add(card)
        while (state.cards.size > 200) state.cards.removeAt(0)
    }

    override fun ruVoices(): List<String> = ruVoice.choices()
    override fun ruVoice(gender: String): String? = ruVoice.voiceFor(gender, state.voiceF, state.voiceM)

    override fun hearVoice(gender: String) = ruVoice.hear(ruVoice.voiceFor(gender, state.voiceF, state.voiceM))

    /** The 👩/👨 button (0.39.0): "f", "m" or "" (the Mac guesses). Goes to the Mac at once; a call keeps it in its history. */
    override fun setOtherGender(gender: String) {
        val from = MacLink.otherGender
        MacLink.chooseOtherGender(gender)
        if (from == MacLink.otherGender) return
        session?.takeIf { it.kind == "call" }?.otherGender = MacLink.otherGender
        Trace.event("other_gender", "from" to from, "to" to MacLink.otherGender, "in_call" to (session?.kind == "call"))
    }

    override fun startCall() {
        if (session?.kind == "call") return
        callStarted()
    }

    override fun stopSession() {
        val s = session ?: return
        session = null
        tones.clear()
        SessionStats.end()
        main.removeCallbacks(exactCheck); state.exactDropped = false
        ruVoice.stop(); macVoice.stop(); levelCall(false)
        state.lastCall = if (s.kind == "call") s.id else null
        state.lastTitle = state.session?.title ?: tr(R.string.call)
        state.session = null
        s.endMs = System.currentTimeMillis()
        // the phrase that was open when the session ended comes a moment later: the history waits for it
        val said = CountDownLatch(1)
        MacLink.stop(rest = { late(s, it) }, done = { said.countDown() })
        val sound = recorder
        recorder = null
        state.recording = false
        wantExact(false)
        MacLink.chooseOtherGender(MacLink.NEW_CALL_GENDER)   // the next call starts afresh; this one keeps its gender in history
        changed()
        thread(name = "session-stop") {
            sound?.finish()
            if (!said.await(REST_MS, TimeUnit.MILLISECONDS)) Trace.event("session_rest", "why" to "late")
            Trace.event("session_end", "id" to s.id, "kind" to s.kind, "seconds" to s.seconds, "lines" to s.lines.size)
            main.post {
                if (state.testArmed && s.kind == "call") {
                    state.testArmed = false
                    state.testHeard = s.lines.isNotEmpty()
                    Trace.event("test_call", "heard" to state.testHeard, "lines" to s.lines.size)
                }
                keep(s)
                CallService.update(app)
            }
        }
    }

    /** A line of [s] that came after its end. */
    private fun late(s: History.Session, line: MacLink.Line) {
        if (line.he.none { it.isLetterOrDigit() }) return
        val side = if (s.kind == "call") "other" else "mic"
        val i = s.lines.indexOfFirst { it.id == line.id && it.side == side }
        val at = if (i >= 0) s.lines[i].at else ((s.endMs - s.startMs) / 1000.0 - (line.latencyS ?: 0.0)).coerceAtLeast(0.0)
        val h = History.Line(line.id, side, at, line.he, line.ru, line.final, "he", line.he, doubt = line.final && line.doubt.phrase)
        if (i >= 0) s.lines[i] = h else s.lines += h
    }

    private fun keep(s: History.Session) {
        if (s.lines.isEmpty() && s.seconds < 3) {   // nothing was heard: no history line
            recordings.delete(s.id)
            disk.execute { history.delete(s.id) }
            return
        }
        refreshSounds()
        val recorded = s.id in state.sounds
        if (state.sounds.values.sum() > Recordings.MUCH) state.note = tr(R.string.rec_much_short)
        // on the phone's storage only when the user asked for it; else until the app closes
        history.hold(s)
        s.forSound = recorded && !state.keepTalks
        if (state.keepTalks || recorded) write(s) else disk.execute { history.forget(s.id) }
        val at = state.history.indexOfFirst { it.id == s.id }
        if (at >= 0) state.history[at] = s else state.history.add(0, s)
        // the same object set again is no change to the list: the call's screen would keep the old lines
        state.historyVersion++
        // a call's transcript opens by itself when it ends
        if (s.kind == "call" && state.lastCall == s.id && session == null) { state.lastCall = null; state.cards.clear(); state.route = "call:${s.id}" }
    }

    /**
     * «Пауза» takes the place of «Слушать» under the same finger: a second touch right after the start is no pause. On 29.12 a talk was
     * most likely lost that way, six minutes of it.
     */
    override fun togglePause() {
        if (!MacLink.paused && session != null && SystemClock.elapsedRealtime() - startedAt < PAUSE_AFTER_MS) {
            Trace.event("pause", "ignored" to true)
            return
        }
        MacLink.paused = !MacLink.paused
        state.session = state.session?.copy(paused = MacLink.paused)
        changed()      // the notification says «● запись» only while it is recorded
    }

    override fun toDialer() {
        sendToBack?.invoke()
    }

    /** Wired, USB or Bluetooth headphones are connected. */
    private fun headphones(): Boolean {
        val audio = app.getSystemService(android.media.AudioManager::class.java) ?: return false
        val kinds = setOf(android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES, android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,
            android.media.AudioDeviceInfo.TYPE_USB_HEADSET, android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            android.media.AudioDeviceInfo.TYPE_BLE_HEADSET)
        return audio.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS).any { it.type in kinds }
    }

    override fun hangUp() {
        levelCall(false)
        val ok = runCatching { CallWatch.hangUp() }.onFailure { Trace.error("hang_up", it) }.getOrDefault(false)
        Trace.event("hang_up", "ok" to ok, "watch_bound" to CallWatch.bound, "audio_mode" to audio.mode)
        // no call left to end, only our session (the call ended already): end the session, no error
        if (!ok && session?.kind == "call" && !CallWatch.inCall(inCall(audio.mode))) { stopSession(); return }
        if (!ok) { levelCall(); state.note = tr(R.string.hang_up_failed); changed() }
    }

    private class Key(val digit: Char, val fromApp: Boolean, val typed: Boolean)

    // A tone straight into the call (CallWatch, Telecom's call); the app no longer jumps to the dialer. Without Telecom's call (CallWatch not bound): a key to the window in front.
    private val tones = Tones<Key> { key ->
        val tone = runCatching { CallWatch.dtmf(key.digit) }.onFailure { Trace.error("dtmf_tone", it) }.getOrDefault(false)
        val ok = tone || (!key.fromApp && calls.isConnected && calls.key(key.digit))
        Trace.event("dtmf", "digit" to (if (key.typed) History.Press.HIDDEN else key.digit).toString(), "ok" to ok, "how" to (if (tone) "tone" else "key"),
            "watch_bound" to CallWatch.bound, "error" to calls.lastError.ifEmpty { null })
        ok
    }

    override fun press(digit: Char, fromApp: Boolean, typed: Boolean) {
        val s = session
        // the trial's keypad is there during the whole call, listening or not
        if (s == null && !viaSpeaker) return
        val item = state.menu.firstOrNull { it.digit == digit }
        val at = (SystemClock.elapsedRealtime() - startedAt) / 1000.0
        tones.press(Key(digit, fromApp, typed)) { ok ->
            if (ok) MacLink.pressed()
            main.post {
                if (session !== s) return@post
                if (ok && s != null) s.presses += if (typed || item == null) History.Press(History.Press.HIDDEN, "", at) else History.Press(digit, item.label, at)
                state.note = if (ok) null else tr(R.string.press_failed, digit.toString())
                if (ok && item != null) { menu.reset(); state.menu.clear() }
                if (!ok) main.postDelayed({ if (state.note?.contains(digit) == true) state.note = null }, 6000)
                changed()
            }
        }
    }

    // ---------- the history screen ----------

    /** By the talk's id; a screen that read a name here is drawn again when it comes. On the main thread. */
    private val names = mutableStateMapOf<String, String>()
    private val asked = HashSet<String>()
    private val namer = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "call-names") }

    /** The other side's name from the phone's call log, looked up for the screen only (no number is stored). Null until it is found. */
    override fun nameOf(s: History.Session): String? {
        if (s.kind == "mic") return tr(R.string.microphone)
        names[s.id]?.let { return it }
        if (state.callLogAllowed && asked.add(s.id)) askName(s, 0)
        return null
    }

    /** The log gets a call a moment after its end: one just ended is asked for again a few times. */
    private fun askName(s: History.Session, tries: Int) {
        val since = System.currentTimeMillis() - s.endMs
        if (tries == 0 && since in 0 until LOG_MS) { main.postDelayed({ askName(s, 0) }, LOG_MS - since); return }
        namer.execute {
            val name = CallNames.find(app, s)
            main.post {
                if (name != null) names[s.id] = name
                else if (tries < NAME_TRIES && since < 600_000) main.postDelayed({ askName(s, tries + 1) }, NAME_AGAIN_MS shl tries)
            }
        }
    }

    /** The name now, for a text that is being made: waits for the log. */
    private fun nameNow(s: History.Session): String? = nameOf(s) ?: if (state.callLogAllowed) CallNames.find(app, s)?.also { names[s.id] = it } else null

    /** The call's text, for Android's share sheet: the activity starts it. */
    fun transcript(id: String): String {
        val s = history.get(id) ?: return ""
        val title = nameNow(s) ?: if (s.kind == "call") tr(R.string.call) else tr(R.string.microphone)
        val date = SimpleDateFormat("dd.MM.yyyy HH:mm", Lang.locale).format(Date(s.startMs))
        return CallText.txt(title, date, s)
    }

    var shareText: ((String) -> Unit)? = null
    /** A file in «Загрузки» to share: its address, type and the chooser's title. */
    var shareFile: ((Uri, String, String) -> Unit)? = null

    override fun shareCall(id: String) {
        shareText?.invoke(transcript(id))
    }

    override fun exportCall(id: String, format: String) {
        val s = history.get(id) ?: return
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(s.startMs))
        val (text, mime) = if (format == "srt") CallText.srt(s) to "application/x-subrip" else transcript(id) to "text/plain"
        try {
            val uri = Trace.download("tirgum-$stamp.$format", mime, text.toByteArray(Charsets.UTF_8))
            Trace.event("call_export", "id" to id, "format" to format, "bytes" to text.length)
            done(tr(R.string.file_saved, "tirgum-$stamp.$format"))
            shareFile?.invoke(uri, mime, if (format == "srt") tr(R.string.srt_title) else tr(R.string.txt_title))
        } catch (e: Throwable) {
            Trace.error("call_export", e, "id" to id)
            state.note = tr(R.string.file_failed, e.message.orEmpty())
        }
    }

    override fun deleteCall(id: String) {
        val s = history.get(id) ?: return
        if (improver?.id == id) endImprove(ImproveStop.USER)
        if (state.improving?.id == id) state.improving = null
        recordings.delete(id)
        dropMailed(id)
        refreshSounds()
        disk.execute { history.delete(id) }
        state.history.removeAll { it.id == id }
        Trace.event("history_delete", "id" to id)
    }

    override fun deleteBroken() {
        for (id in history.broken) { recordings.delete(id); dropMailed(id) }
        refreshSounds()
        disk.execute { history.deleteBroken(); main.post { state.brokenTalks = history.broken.size } }
    }

    override fun report(): Report {
        val s = session ?: history.all().maxByOrNull { it.startMs }
        val memory = android.app.ActivityManager.MemoryInfo().also { app.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(it) }
        fun gb(bytes: Long) = "%.1f".format(Lang.locale, bytes / 1e9)
        return Report(
            version = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}" + BuildConfig.COMMIT.let { if (it.isEmpty()) ")" else ", $it)" },
            android = "${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})",
            phone = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}",
            mode = tr(if (state.exactOffered && state.phoneMode == "exact") R.string.mode_exact_full else R.string.mode_fast),
            pack = tr(if (state.exactOffered && state.exactReady) R.string.packs_hint_full else if (state.phoneReady) R.string.packs_hint_standard else R.string.packs_hint_none),
            seconds = s?.let { if (it === session) (System.currentTimeMillis() - it.startMs) / 1000 else it.seconds },
            phrases = s?.lines.orEmpty().toList().map { it.original to it.ru },
            memory = tr(R.string.report_memory_values, android.os.Debug.getPss() / 1024, gb(memory.availMem), gb(memory.totalMem)),
            errors = Trace.errors(),
            sound = s?.takeIf { it !== session }?.let { recordings.file(it.id)?.length() },
            going = session != null,
            details = Diagnostics.lines(app, state, models),
            session = Diagnostics.session(),
            log = Trace.log(Report.LOG_LINES),
            startMs = s?.startMs,
            contact = s?.takeIf { it.kind == "call" }?.let { if (it === session) CallWatch.who else nameNow(it) },
        )
    }

    var mail: ((android.content.Intent) -> Unit)? = null

    override fun openMail(text: String, withSound: Boolean) {
        val sound = if (withSound) history.all().maxByOrNull { it.startMs }?.let { recordings.file(it.id) } else null
        if (sound == null || sound.length() <= SoundTail.MAX) return sendMail(text, sound)
        thread(name = "report-sound") {
            val tail = File(mailed, sound.name)
            val cut = runCatching { SoundTail.cut(sound, tail) }.onFailure { Trace.error("report_sound", it) }.isSuccess
            main.post { sendMail(text, if (cut) tail else sound) }
        }
    }

    /** The ends of recordings cut for a letter: the mail app reads them while the letter is written. */
    private val mailed get() = File(app.cacheDir, "report")

    private fun dropMailed(id: String) { mailed.listFiles { f -> f.name.substringBeforeLast('.') == id }?.forEach { it.delete() } }

    /** At the app's start: a letter of yesterday has gone. */
    private fun dropOldMailed() {
        val old = System.currentTimeMillis() - 86_400_000L
        mailed.listFiles { f -> f.lastModified() < old }?.forEach { it.delete() }
    }

    private fun sendMail(text: String, sound: File?) {
        val subject = tr(R.string.report_subject, BuildConfig.VERSION_NAME)
        val uri = sound?.let(::shared)
        val mime = sound?.let(Recordings::mime)
        runCatching { mail?.invoke(Report.mail(subject, text, uri, mime, Report.mailApps(app))) }.onFailure {
            // no mail app: the letter is copied, and any app the user picks can take it
            Trace.event("report_mail", "error" to it.javaClass.simpleName)
            app.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText(subject, text))
            runCatching { mail?.invoke(Report.share(subject, text, uri, mime)) }.onFailure { e -> Trace.error("report_share", e) }
            val note = tr(R.string.report_no_mail, Report.TO)
            state.note = note
            main.postDelayed({ if (state.note == note) state.note = null }, 20_000) // or it stays over the next talk
        }
    }

    override fun armTest() {
        state.testArmed = true
        state.testHeard = null
        Trace.event("test_call", "armed" to true)
    }

    /**
     * «Очистить журнал» (0.19.3): the journals go (asked first on the screen); a new journal begins. Not
     * while the journal is being packed.
     */
    override fun clearLog() {
        if (state.sharing) return
        state.sharing = true
        thread(name = "clear-log") {
            val r = runCatching { Trace.clear() }
            main.post {
                state.sharing = false
                state.logLine = r.fold({ (files, bytes) -> tr(R.string.log_cleared, files, "%.1f".format(Locale.US, bytes / 1e6)) },
                    { tr(R.string.log_not_cleared, it.message.orEmpty()) })
            }
        }
    }

    /** Saves the journal to Downloads/Tirgum, nothing else (the settings, the notification's «Сохранить журнал»). */
    override fun saveLog() = packLog(send = false)

    /** The same, then the share sheet. */
    override fun share() = packLog(send = true)

    private fun packLog(send: Boolean) {
        if (state.sharing) return
        state.sharing = true
        state.logLine = tr(R.string.log_collecting)
        thread(name = "share") {
            try {
                val (saved, bytes) = Trace.pack()
                main.post {
                    state.sharing = false
                    state.logLine = tr(R.string.log_saved, "${Trace.LOG_FOLDER}/${saved.name}")
                    done(tr(R.string.log_saved, Trace.LOG_FOLDER))
                    // also when pressed in the notification, with no window of the app in front
                    if (!send) android.widget.Toast.makeText(app, tr(R.string.log_saved, Trace.LOG_FOLDER), android.widget.Toast.LENGTH_SHORT).show()
                    if (send) shareFile?.invoke(saved.uri, "application/zip", tr(R.string.log_title))
                }
            } catch (e: Throwable) {
                Trace.error("share_error", e)
                main.post {
                    state.sharing = false
                    state.logLine = tr(R.string.log_failed, e.message.orEmpty())
                    if (!send) android.widget.Toast.makeText(app, tr(R.string.log_failed, e.message.orEmpty()), android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    companion object {
        /** Switches kept in the app's preferences, not in LiveSettings. */
        val PREF_KNOBS = setOf("me_chosen")
        /** After so many phrases in a row without the Mac's voice the phone's voice reads the rest of the call. */
        /** The preference: the phone's microphone was muted by [micToggle] without Telecom. */
        private const val PHONE_MUTED = "phone_muted"
        /** The call log is asked this long after a call at the earliest, then a few times more. */
        private const val LOG_MS = 3_000L
        /** How long the audio mode must be out of a call before the trial takes the call for ended, without Telecom's word. */
        private const val CALL_OVER_MS = 1_500L
        /** A session is not paused before this: see [togglePause]. */
        const val PAUSE_AFTER_MS = 2_000L
        private const val NAME_AGAIN_MS = 5_000L
        private const val NAME_TRIES = 4
        const val MAC_VOICE_MISSES = 2
        const val IDLE_MS = 5 * 60_000L
        /** Phones sold as 12 GB and more. */
        const val ROOMY = 10_000_000_000L
        /** The text of a talk being improved is written every so many phrases. */
        const val IMPROVE_SAVE = 10
        /** How long the history waits for the last phrase of a session that has ended (over [PhoneEngine.FINISH_MS]). */
        const val REST_MS = 4000L
        fun clock(seconds: Double): String {
            val s = seconds.toLong().coerceAtLeast(0)
            return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
        }
    }
}
