package app.tirgumlive.adb

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.nsd.NsdManager
import android.os.IBinder
import android.util.Log
import android.os.Handler
import android.os.Looper
import app.tirgumlive.App
import app.tirgumlive.MainActivity
import app.tirgumlive.R
import app.tirgumlive.Trace
import app.tirgumlive.tr
import app.tirgumlive.shell.ShellLink
import app.tirgumlive.ui.Pairing
import kotlin.concurrent.thread

/**
 * Pairing with Wireless debugging, once. The code dialog of «Подключить устройство с кодом» closes as soon as
 * Settings goes to the background, so the six digits are typed into this service's notification, over Settings.
 * (The same flow as Shizuku's pairing service.)
 *
 * While it runs it watches mDNS for the pairing port; when the dialog is open the notification asks for the code.
 * On success it starts the shell process right away ([ShellLink.start]).
 *
 * A phone that was paired before needs no code: the service waits for Wireless debugging alone and starts the process.
 * Every change goes to the guide in the app ([app.tirgumlive.ui.CallGuideScreen]).
 */
class PairingService : Service() {
    private var watcher: Adb.Watcher? = null
    @Volatile private var port = -1
    @Volatile private var host = "127.0.0.1"
    /** A code is being checked or the process started: the window with the code closes then by itself. */
    @Volatile private var working = false
    private val names by lazy { PhoneSettings.names(this) }
    private val main = Handler(Looper.getMainLooper())
    private val tooLong = Runnable { finish() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, tr(R.string.pair_channel), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                setShowBadge(false)
            })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                if (working) return START_NOT_STICKY
                foreground(searching())
                say(Pairing.SEARCHING)
                main.removeCallbacks(tooLong)
                main.postDelayed(tooLong, WAIT_MS)
                watch()
            }
            ACTION_REPLY -> {
                val code = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_CODE)?.toString().orEmpty()
                val p = intent.getIntExtra(KEY_PORT, -1)
                val h = intent.getStringExtra(KEY_HOST) ?: host
                foreground(simple(tr(R.string.pair_checking), ""))
                if (p > 0) pair(h, p, code.filter { it.isDigit() }) else watch()
            }
            ACTION_STOP -> { foreground(searching()); finish() }
            else -> return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    private fun say(step: Pairing, error: String = "") = App.core.pairing(step, error)

    private fun watch() {
        if (Adb.isPaired(this)) return reconnect()
        if (watcher != null && port == -1) return
        stopWatch()
        port = -1
        val nsd = getSystemService(NsdManager::class.java) ?: return
        watcher = Adb.Watcher(nsd, Adb.PAIRING, onLost = {
            if (!working) {
                port = -1
                notifyManager().notify(ID, searching())
                say(Pairing.SEARCHING)
            }
        }) { h, p ->
            if (p == port || working) return@Watcher
            port = p
            host = h.hostAddress ?: "127.0.0.1"
            Log.i(TAG, "pairing port $host:$p")
            notifyManager().notify(ID, askCode(host, p))
            say(Pairing.ASK)
        }.also { it.start() }
    }

    /** Paired already: as soon as Wireless debugging is on, the process starts. */
    private fun reconnect() {
        stopWatch()
        val nsd = getSystemService(NsdManager::class.java) ?: return
        watcher = Adb.Watcher(nsd, Adb.CONNECT) { _, _ ->
            if (working) return@Watcher
            working = true
            thread(name = "adb-reconnect") {
                notifyManager().notify(ID, simple(tr(R.string.pair_starting), ""))
                say(Pairing.STARTING)
                ShellLink.wanted(this)
                val ok = ShellLink.start(this)
                working = false
                if (!ok && !Adb.isPaired(this)) {
                    // the phone forgot the pairing: from here on as the first time
                    say(Pairing.SEARCHING)
                    notifyManager().notify(ID, searching())
                    watch()
                } else ended(ok)
            }
        }.also { it.start() }
    }

    private fun ended(ok: Boolean) {
        stopWatch()
        val why = ShellLink.lastError.ifEmpty { tr(R.string.pair_no_start_text) }
        say(if (ok) Pairing.IDLE else Pairing.FAILED, if (ok) "" else tr(R.string.guide_no_start, why))
        done(if (ok) simple(tr(R.string.pair_works), tr(R.string.pair_works_text)) else simple(tr(R.string.pair_no_start), why))
    }

    private fun pair(h: String, p: Int, code: String) {
        working = true
        say(Pairing.CHECKING)
        thread(name = "adb-pair") {
            val result = runCatching { Adb.pair(this, h, p, code) }
            val error = result.exceptionOrNull()
            Trace.event("adb_pair", "ok" to result.isSuccess, "error" to error?.message?.take(200))
            if (error == null) {
                stopWatch()
                notifyManager().notify(ID, simple(tr(R.string.pair_done), tr(R.string.pair_starting)))
                say(Pairing.STARTING)
                ShellLink.wanted(this)
                val ok = ShellLink.start(this)
                working = false
                ended(ok)
            } else {
                val text = when {
                    Adb.wrongCode(error) -> tr(R.string.pair_wrong, names.pairCode)
                    error is java.net.ConnectException -> tr(R.string.pair_closed)
                    else -> tr(R.string.pair_other, error.message ?: error.toString())
                }
                port = -1
                working = false
                say(Pairing.FAILED, text)
                notifyManager().notify(ID, simple(tr(R.string.pair_failed), text, retry = true))
            }
        }
    }

    private fun done(n: Notification) {
        stopForeground(STOP_FOREGROUND_DETACH)
        notifyManager().notify(ID, n)
        stopSelf()
    }

    private fun finish() {
        stopWatch()
        main.removeCallbacks(tooLong)
        if (!working) say(Pairing.IDLE)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopWatch() {
        watcher?.stop()
        watcher = null
    }

    override fun onDestroy() {
        stopWatch()
        main.removeCallbacks(tooLong)
        super.onDestroy()
    }

    private fun foreground(n: Notification) {
        try {
            startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } catch (e: Throwable) {
            Log.w(TAG, "startForeground", e)
            notifyManager().notify(ID, n)
        }
    }

    private fun notifyManager() = getSystemService(NotificationManager::class.java)

    private fun builder() = Notification.Builder(this, CHANNEL)
        .setSmallIcon(android.R.drawable.ic_btn_speak_now)
        .setOnlyAlertOnce(false)
        .setContentIntent(MainActivity.open(this, "pair"))

    private fun searching(): Notification = builder()
        .setContentTitle(tr(if (Adb.isPaired(this)) R.string.pair_wait_again else R.string.pair_wait))
        .setContentText(if (Adb.isPaired(this)) tr(R.string.pair_wait_on) else tr(R.string.pair_wait_text, names.pairCode))
        .addAction(stopAction())
        .build()

    private fun askCode(h: String, p: Int): Notification {
        val input = RemoteInput.Builder(KEY_CODE).setLabel(tr(R.string.pair_digits)).build()
        val reply = PendingIntent.getForegroundService(this, 1,
            Intent(this, PairingService::class.java).setAction(ACTION_REPLY).putExtra(KEY_PORT, p).putExtra(KEY_HOST, h),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return builder()
            .setContentTitle(tr(R.string.pair_ask))
            .setContentText(tr(R.string.pair_ask_text))
            .addAction(Notification.Action.Builder(null, tr(R.string.pair_enter), reply).addRemoteInput(input).build())
            .addAction(stopAction())
            .build()
    }

    private fun simple(title: String, text: String, retry: Boolean = false): Notification = builder()
        .setContentTitle(title)
        .setContentText(text)
        .setStyle(Notification.BigTextStyle().bigText(text))
        .apply { if (retry) addAction(stopAction()) }
        .build()

    private fun stopAction(): Notification.Action = Notification.Action.Builder(null, tr(R.string.cancel),
        PendingIntent.getService(this, 2, Intent(this, PairingService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
    ).build()

    companion object {
        private const val TAG = "TirgumAdb"
        private const val CHANNEL = "adb_pairing"
        private const val ID = 7301
        /** Nobody opened the window for this long: the service goes, the guide starts it again. */
        private const val WAIT_MS = 10 * 60_000L
        private const val ACTION_START = "start"
        private const val ACTION_REPLY = "reply"
        private const val ACTION_STOP = "stop"
        private const val KEY_CODE = "code"
        private const val KEY_PORT = "port"
        private const val KEY_HOST = "host"

        fun start(context: Context) {
            context.startForegroundService(Intent(context, PairingService::class.java).setAction(ACTION_START))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PairingService::class.java))
        }
    }
}
