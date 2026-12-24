package app.tirgumlive.shell

import app.tirgumlive.R
import app.tirgumlive.tr
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Binder
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import app.tirgumlive.BuildConfig
import app.tirgumlive.ICallAudio
import app.tirgumlive.Trace
import app.tirgumlive.adb.Adb
import java.security.SecureRandom
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * The app's side of its own shell process ([ShellMain]): starts it through [Adb] and keeps its [ICallAudio] binder.
 * Nobody has to install Shizuku beside it.
 *
 * Start: an adb session to the phone (needs «Отладка по Wi-Fi» on, or the WRITE_SECURE_SETTINGS grant that the
 * first start gives the app, so it can switch Wireless debugging on for a moment by itself, e.g. after a reboot),
 * then `app_process` with this APK as the shell user. The process lives on after the adb session closes and after
 * Wireless debugging is switched off, until the phone restarts.
 */
object ShellLink {
    private const val TAG = "TirgumShell"
    private const val ADB_WIFI = "adb_wifi_enabled"

    enum class State { NOT_PAIRED, OFF, STARTING, READY }

    /** The app's own binder, given back to the shell process: its death tells the process the app died. */
    val appToken: IBinder = Binder()

    @Volatile var service: ICallAudio? = null
        private set
    /** versionCode of the APK the running shell process was started from. */
    @Volatile var serviceVersion = 0
        private set
    @Volatile var lastError = ""
        private set
    @Volatile private var starting = false
    @Volatile private var lastAttempt = 0L
    /** Failed starts in a row: automatic tries wait 1, 2, 4… up to 15 minutes. */
    @Volatile private var failures = 0
    /** Called (any thread) when the binder came or went, or a start began or ended. */
    val listeners = CopyOnWriteArrayList<() -> Unit>()

    private const val SWITCHED = "wireless_switched"
    private const val STOPPED = "stopped"
    private fun prefs(context: Context) = context.getSharedPreferences("shell", Context.MODE_PRIVATE)

    /** The user stopped the process ([stop]): it does not come back by itself, only when asked. */
    fun stopped(context: Context): Boolean = prefs(context).getBoolean(STOPPED, false)

    /** The user wants the call sound (again). */
    fun wanted(context: Context) { if (stopped(context)) prefs(context).edit().remove(STOPPED).commit() }

    /**
     * At the app's start: a start that never ended (the app was killed in the middle) left Wireless debugging on.
     * It was the app that switched it on, so the app switches it off.
     */
    fun tidy(context: Context) {
        if (!prefs(context).getBoolean(SWITCHED, false)) return
        val off = !wirelessOn(context) || runCatching { Settings.Global.putInt(context.contentResolver, ADB_WIFI, 0) }.getOrDefault(false)
        if (off) prefs(context).edit().remove(SWITCHED).commit()
        Trace.event("shell_link", "event" to "left_on", "off" to off)
    }

    private fun changed() = listeners.forEach { runCatching { it() } }

    /** READY only for a process of this APK's version: an older one (left from before an update) counts as OFF. */
    fun state(context: Context): State = when {
        service?.asBinder()?.pingBinder() == true && serviceVersion == BuildConfig.VERSION_CODE -> State.READY
        starting -> State.STARTING
        !Adb.isPaired(context) -> State.NOT_PAIRED
        else -> State.OFF
    }

    /** Android 17 refused to switch Wireless debugging (it wants MANAGE_DEBUGGING): the user switches it. */
    @Volatile private var switchRefused = false

    /** The app may switch Wireless debugging on by itself (granted by the first start; not on Android 17). */
    fun canSwitchWireless(context: Context): Boolean = !switchRefused &&
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /** It may do so now, without being asked: only on a network it knows ([KnownWifi]); elsewhere Android would ask the user. */
    private fun switchesItself(context: Context): Boolean = canSwitchWireless(context) && KnownWifi.trusted(context)

    /** Paired, not running, and the app cannot bring it back alone: the user has to switch Wireless debugging on. */
    fun needsUser(context: Context): Boolean = !stopped(context) && state(context) == State.OFF && !wirelessOn(context) &&
        (!switchesItself(context) || failures > 0) && SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime() > HANDOVER_MS

    /** False also when Android does not let the app read it. */
    fun wirelessOn(context: Context): Boolean =
        runCatching { Settings.Global.getInt(context.contentResolver, ADB_WIFI, 0) == 1 }.getOrDefault(false)

    /** From [ShellProvider]: a shell process offers its binder. True when it is ours (the token matches). */
    fun accept(context: Context, binder: IBinder, token: String, version: Int): Boolean {
        if (token != token(context)) {
            Log.w(TAG, "a shell process with another token: refused")
            return false
        }
        if (stopped(context)) {
            // it was told to end and did not hear it
            runCatching { ICallAudio.Stub.asInterface(binder).destroy() }
            return false
        }
        val old = service
        if (old != null && old.asBinder() != binder && old.asBinder().pingBinder()) {
            runCatching { old.destroy() }
        }
        val s = ICallAudio.Stub.asInterface(binder)
        service = s
        serviceVersion = version
        if (version == BuildConfig.VERSION_CODE) lastError = ""
        runCatching {
            binder.linkToDeath({
                if (service?.asBinder() == binder) service = null
                Trace.event("shell_link", "event" to "died")
                changed()
            }, 0)
        }
        Trace.event("shell_link", "event" to "binder", "version" to version)
        changed()
        // the APK was updated under a running process: start the new code when adb allows
        if (version != BuildConfig.VERSION_CODE) kick(context, force = true)
        return true
    }

    /** How long after the app's start an automatic start waits for a running process's binder. */
    private const val HANDOVER_MS = 8_000L
    /** The old process's version a relaunch was tried for: one try each, then adb. */
    @Volatile private var relaunchTried = 0

    /** Starts the process in the background if it should be running and is not; unless [force], with a growing pause after failures. [asked]: the user pressed it. */
    fun kick(context: Context, force: Boolean = false, asked: Boolean = false) {
        val ctx = context.applicationContext
        if (asked) wanted(ctx) else if (stopped(ctx)) return
        val alive = service?.asBinder()?.pingBinder() == true
        val current = alive && serviceVersion == BuildConfig.VERSION_CODE
        if (current || starting) return
        // an update: the old process starts the new one itself, no Wireless debugging needed
        if (alive && relaunchTried != serviceVersion) {
            relaunchTried = serviceVersion
            thread(name = "shell-relaunch") { relaunch(ctx) }
            return
        }
        if (!Adb.isPaired(ctx)) return
        val now = SystemClock.elapsedRealtime()
        // Just started (after an update the old process hands its binder over within a few seconds): wait for it,
        // so that it can start the new one; adb comes only if it does not.
        if (!force && !alive && now - android.os.Process.getStartElapsedRealtime() < HANDOVER_MS) return
        val pause = minOf(60_000L shl minOf(failures, 4), 15 * 60_000L)
        if (!force && now - lastAttempt < pause) return
        // Wireless debugging off and no way to switch it on: nothing to try until the user does
        if (!force && !wirelessOn(ctx) && !switchesItself(ctx)) return
        lastAttempt = now
        thread(name = "shell-start") { start(ctx, asked) }
    }

    /**
     * Starts the shell process and waits for its binder. Not on the main thread. True when the binder is here.
     * When the app switched Wireless debugging on for this, it switches it off again afterwards.
     * On a network it does not know it switches only when [asked]: Android then asks the user whether to allow it there.
     */
    @Synchronized
    fun start(context: Context, asked: Boolean = false): Boolean {
        val ctx = context.applicationContext
        if (service?.asBinder()?.pingBinder() == true && serviceVersion == BuildConfig.VERSION_CODE) return true
        starting = true
        lastAttempt = SystemClock.elapsedRealtime()
        changed()
        val t0 = SystemClock.elapsedRealtime()
        var switchedOn = false
        try {
            if (!wirelessOn(ctx) && (asked && canSwitchWireless(ctx) || switchesItself(ctx))) {
                try {
                    // on the disk first: whatever happens to the app, the next start switches it off ([tidy])
                    prefs(ctx).edit().putBoolean(SWITCHED, true).commit()
                    Settings.Global.putInt(ctx.contentResolver, ADB_WIFI, 1)
                    switchedOn = true
                } catch (e: SecurityException) {
                    prefs(ctx).edit().remove(SWITCHED).commit()
                    // Android 17: «Permission denial, must have one of: [android.permission.MANAGE_DEBUGGING]».
                    // Go on: Wireless debugging may be on already (and only unreadable).
                    switchRefused = true
                    Trace.event("shell_link", "event" to "switch_refused", "error" to e.message?.take(200))
                }
            }
            val adb = Adb.open(ctx, discoverMs = if (switchedOn) 15_000 else 6_000)
            val pkg = ctx.packageName
            // the bracket keeps this command's own line from matching
            adb.shell("pkill -f 'tirgumlive_shel[l]'; true", 4_000)
            val grant = adb.shell("pm grant $pkg android.permission.WRITE_SECURE_SETTINGS 2>&1; echo rc=\$?", 6_000)
            val apk = ctx.applicationInfo.sourceDir
            val main = ShellMain::class.java.name
            // setsid + /dev/null: the process must not die with the adb session; the sleep keeps the session open
            // until app_process is up (adbd kills a child that is still starting when the stream closes)
            val cmd = "setsid sh -c 'CLASSPATH=$apk exec app_process /system/bin --nice-name=tirgumlive_shell " +
                "$main ${token(ctx)} ${BuildConfig.VERSION_CODE} $pkg' </dev/null >/dev/null 2>&1 & sleep 2; echo launched"
            val out = adb.shell(cmd, 6_000)
            val deadline = SystemClock.elapsedRealtime() + 10_000
            while (SystemClock.elapsedRealtime() < deadline &&
                !(service?.asBinder()?.pingBinder() == true && serviceVersion == BuildConfig.VERSION_CODE)) {
                Thread.sleep(150)
            }
            val ok = service?.asBinder()?.pingBinder() == true
            lastError = if (ok) "" else tr(R.string.shell_silent, out)
            failures = if (ok) 0 else failures + 1
            if (ok) KnownWifi.remember(ctx)
            Trace.event("shell_link", "event" to "start", "ok" to ok, "ms" to (SystemClock.elapsedRealtime() - t0),
                "switched_on" to switchedOn, "grant" to grant.take(200), "launch" to out.take(200))
            return ok
        } catch (e: Throwable) {
            lastError = (e.message ?: e.toString()).let {
                if (switchRefused && !wirelessOn(ctx)) tr(R.string.shell_switch, it) else it
            }
            failures++
            // Android took the switch back: it does not trust this network and has asked the user
            if (switchedOn && !wirelessOn(ctx)) KnownWifi.refuse(ctx)
            Log.w(TAG, "start", e)
            Trace.event("shell_link", "event" to "start", "ok" to false, "error" to lastError.take(300),
                "switched_on" to switchedOn, "ms" to (SystemClock.elapsedRealtime() - t0))
            return false
        } finally {
            if (switchedOn && runCatching { Settings.Global.putInt(ctx.contentResolver, ADB_WIFI, 0) }.getOrDefault(false))
                prefs(ctx).edit().remove(SWITCHED).commit()
            starting = false
            changed()
        }
    }

    /** Asks the running older process to start this APK's one, and waits for its binder. */
    private fun relaunch(ctx: Context): Boolean {
        val old = service ?: return false
        val from = serviceVersion
        starting = true
        changed()
        val t0 = SystemClock.elapsedRealtime()
        try {
            val result = runCatching { old.relaunch(ctx.applicationInfo.sourceDir, BuildConfig.VERSION_CODE) }
                .getOrElse { "error: $it" }
            val deadline = SystemClock.elapsedRealtime() + 10_000
            while (result == "ok" && SystemClock.elapsedRealtime() < deadline &&
                !(service?.asBinder()?.pingBinder() == true && serviceVersion == BuildConfig.VERSION_CODE)) {
                Thread.sleep(150)
            }
            val ok = service?.asBinder()?.pingBinder() == true && serviceVersion == BuildConfig.VERSION_CODE
            if (ok) {
                failures = 0
                lastError = ""
            }
            Trace.event("shell_link", "event" to "relaunch", "ok" to ok, "from" to from, "result" to result.take(200),
                "ms" to (SystemClock.elapsedRealtime() - t0))
            return ok
        } finally {
            starting = false
            changed()
        }
    }

    /** Ends the shell process (from the settings: «Остановить»); it stays ended until the user starts it. */
    fun stop(context: Context) {
        prefs(context).edit().putBoolean(STOPPED, true).commit()
        Trace.event("shell_link", "event" to "stopped")
        val s = service
        service = null
        if (s != null) runCatching { s.destroy() }
        changed()
    }

    private val tokenLock = Any()

    /**
     * A random token for this install: the shell process must show it to [ShellProvider]. Its own lock, not
     * ShellLink's: [start] holds that while it waits for the binder, and [accept] needs the token to take it.
     */
    fun token(context: Context): String {
        synchronized(tokenLock) {
            val prefs = prefs(context)
            prefs.getString("token", null)?.let { return it }
            val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val t = bytes.joinToString("") { "%02x".format(it) }
            prefs.edit().putString("token", t).commit()
            return t
        }
    }
}
