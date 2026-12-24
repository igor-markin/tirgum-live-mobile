package app.tirgumlive.shell

import android.annotation.SuppressLint
import android.content.AttributionSource
import android.content.pm.ApplicationInfo
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import app.tirgumlive.CallAudioService
import app.tirgumlive.ShellEnv
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * The call-audio process, started by [ShellLink] through the app's own adb session:
 *
 *     CLASSPATH=<this APK> app_process /system/bin --nice-name=tirgumlive_shell app.tirgumlive.shell.ShellMain <token> <version> <package>
 *
 * It runs as the shell user (uid 2000), which Android lets record a phone call. It hands its [CallAudioService]
 * binder to the app through the app's [ShellProvider] and then serves it; when the app's process dies it hands the
 * binder again to the next one; an app the user stopped is left alone until it is opened. It ends when the app asks ([CallAudioService.destroy]), when the app is gone
 * (uninstalled) or keeps dying at its start, or with the phone.
 */
object ShellMain {
    private const val TAG = "TirgumShell"

    @JvmStatic
    fun main(args: Array<String>) {
        if (args.size < 3) {
            System.err.println("usage: ShellMain <token> <version> <package>")
            exitProcess(2)
        }
        val (token, version, pkg) = args
        launchToken = token
        launchPackage = pkg
        Log.i(TAG, "start pid ${Process.myPid()} uid ${Process.myUid()} version $version")
        Looper.prepareMainLooper()
        // AudioRecord needs an ActivityThread with a system context. ActivityThread creates its Handler
        // on the calling thread's looper, so it must be made here, on the main thread, before anything else (as
        // scrcpy does); made later on a binder thread it throws.
        runCatching { ShellEnv.prepare() }.onFailure { Log.w(TAG, "shell environment", it) }
        val service = CallAudioService()
        thread(name = "deliver", isDaemon = true) { deliverForever(service, token, version.toIntOrNull() ?: 0, pkg) }
        Looper.loop()
    }

    @Volatile private var launchToken = ""
    @Volatile private var launchPackage = ""
    /** The app's APK lives here; anything else (or a quote) is refused. */
    private val APK = Regex("/data/app/[A-Za-z0-9._~=+/-]+/base\\.apk")

    internal fun isInstalledApk(path: String) = APK.matches(path) && "/../" !in path

    /**
     * After an update: starts the new APK's process the way [ShellLink] does over adb, from this process, which
     * is already the shell user. No Wireless debugging needed. This process keeps serving until the app, given
     * the new binder, ends it; if the new one never comes, nothing is lost.
     */
    fun relaunch(apk: String, version: Int): String {
        if (!isInstalledApk(apk)) return "refused: $apk"
        val main = ShellMain::class.java.name
        val cmd = "setsid sh -c 'CLASSPATH=$apk exec app_process /system/bin --nice-name=tirgumlive_shell " +
            "$main $launchToken $version $launchPackage' </dev/null >/dev/null 2>&1 &"
        val p = ProcessBuilder("/system/bin/sh", "-c", cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText().trim()
        val code = p.waitFor()
        Log.i(TAG, "relaunch $version: $code $out")
        return if (code == 0) "ok" else "sh: $code $out"
    }

    private const val CHECK_S = 3L
    /** The process that took the binder last; 0: it did not say. */
    @Volatile private var appPid = 0

    /** Whether process [pid] is still [pkg]'s (its number may have gone to another); true when that is not known. */
    internal fun isRunning(pid: Int, pkg: String, proc: java.io.File = java.io.File("/proc")): Boolean {
        if (pid <= 0) return true
        val dir = java.io.File(proc, "$pid")
        if (!dir.exists()) return false
        val name = runCatching { java.io.File(dir, "cmdline").readText() }.getOrNull()?.substringBefore('\u0000')?.trim()
        return name.isNullOrEmpty() || name == pkg || name.startsWith("$pkg:")
    }

    /**
     * The app that dies right after it took the binder, time after time: handing it over starts the app, so this process would keep
     * a crashing app going round for ever. [LIMIT] quick deaths in a row, and it ends itself.
     */
    internal class QuickDeaths {
        private var inARow = 0
        /** The app died [livedMs] after the hand-over. True: enough. */
        fun died(livedMs: Long): Boolean {
            inARow = if (livedMs < QUICK_MS) inARow + 1 else 0
            return inARow >= LIMIT
        }
        companion object { const val QUICK_MS = 10_000L; const val LIMIT = 3 }
    }

    /**
     * «Остановить» in Android's settings: the app stays stopped until the user opens it, and handing the binder over would start it.
     * On 24.12 it came back in a second or two, and without waiting for calls, which Android does not let it begin in the background.
     * [stopped] is null when that is not known (or the app is gone): then the hand-over itself tells.
     */
    internal fun waitWhileStopped(stopped: () -> Boolean?, pause: () -> Unit) {
        var waited = false
        while (stopped() == true) {
            if (!waited) Log.i(TAG, "the app is stopped by the user: wait until it is opened")
            waited = true
            pause()
        }
        if (waited) Log.i(TAG, "the app was opened")
    }

    /** ApplicationInfo.FLAG_STOPPED of [pkg], asked of the system itself: the app's own PackageManager may answer from its cache. */
    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    private fun isStopped(pkg: String): Boolean? = runCatching {
        val binder = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, "package") as IBinder
        val pm = Class.forName("android.content.pm.IPackageManager\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, binder)!!
        val get = pm.javaClass.methods.first { it.name == "getApplicationInfo" && it.parameterTypes.size == 3 }
        // the flags are a long since Android 13
        val none: Any = if (get.parameterTypes[1] == Long::class.javaPrimitiveType) 0L else 0
        val info = get.invoke(pm, pkg, none, Process.myUid() / 100_000) as ApplicationInfo?
        info?.let { it.flags and ApplicationInfo.FLAG_STOPPED != 0 }
    }.onFailure { Log.w(TAG, "is the app stopped", it) }.getOrNull()

    /** Hands the binder to the app, waits for the app's process to die, hands it again. */
    private fun deliverForever(service: Binder, token: String, version: Int, pkg: String) {
        var failures = 0
        val deaths = QuickDeaths()
        while (true) {
            waitWhileStopped({ isStopped(pkg) }) { Thread.sleep(CHECK_S * 1_000) }
            val app = runCatching { deliver(service, token, version, pkg) }
                .onFailure { Log.w(TAG, "deliver", it) }.getOrNull()
            if (app == null) {
                failures++
                // the app was uninstalled, or it refuses this process (an older token): nothing to serve
                if (failures >= 20) {
                    Log.w(TAG, "the app does not take the binder: exit")
                    exitProcess(0)
                }
                Thread.sleep(3_000)
                continue
            }
            failures = 0
            val taken = SystemClock.elapsedRealtime()
            val dead = java.util.concurrent.CountDownLatch(1)
            val recipient = IBinder.DeathRecipient { dead.countDown() }
            val linked = runCatching { app.linkToDeath(recipient, 0) }.isSuccess          // false: it is dead already
            // The notice of its death may never come: on 23.12 this thread waited for one for two hours, and an updated app was left
            // without the call sound. /proc is asked, not the app: a call would wake a frozen app.
            while (linked && !dead.await(CHECK_S, java.util.concurrent.TimeUnit.SECONDS) && app.isBinderAlive && isRunning(appPid, pkg)) Unit
            if (deaths.died(SystemClock.elapsedRealtime() - taken)) {
                Log.w(TAG, "the app dies as soon as it starts: exit")
                exitProcess(0)
            }
            Log.i(TAG, "the app's process died: hand the binder to the next one")
            Thread.sleep(1_000)
        }
    }

    /**
     * One hand-over through the app's provider (`<package>.shell`), the way Shizuku hands its binder:
     * IActivityManager.getContentProviderExternal, then IContentProvider.call. Returns the app's own binder (its
     * death means the app's process died), or null when the app said no.
     */
    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    private fun deliver(service: Binder, token: String, version: Int, pkg: String): IBinder? {
        val authority = "$pkg.shell"
        val sm = Class.forName("android.os.ServiceManager")
        val amBinder = sm.getMethod("getService", String::class.java).invoke(null, "activity") as IBinder
        val am = Class.forName("android.app.IActivityManager\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, amBinder)!!
        val get = am.javaClass.methods.first { it.name == "getContentProviderExternal" && it.parameterTypes.size == 4 }
        val holder = get.invoke(am, authority, 0, null, authority) ?: return null
        val provider = holder.javaClass.getField("provider").get(holder) ?: return null
        try {
            val extras = Bundle().apply {
                putBinder(ShellProvider.KEY_BINDER, service)
                putString(ShellProvider.KEY_TOKEN, token)
                putInt(ShellProvider.KEY_VERSION, version)
            }
            val call = provider.javaClass.methods.first {
                it.name == "call" && it.parameterTypes.size == 5 && it.parameterTypes[0] == AttributionSource::class.java
            }
            val source = AttributionSource.Builder(Process.myUid()).setPackageName("com.android.shell").build()
            val reply = call.invoke(provider, source, authority, ShellProvider.METHOD, null, extras) as Bundle?
            appPid = reply?.getInt(ShellProvider.KEY_PID) ?: 0
            return reply?.getBinder(ShellProvider.KEY_BINDER)
        } finally {
            runCatching {
                am.javaClass.methods.first { it.name == "removeContentProviderExternal" && it.parameterTypes.size == 2 }
                    .invoke(am, authority, null)
            }
        }
    }
}
