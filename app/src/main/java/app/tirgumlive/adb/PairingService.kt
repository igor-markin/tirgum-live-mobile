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
import app.tirgumlive.R
import app.tirgumlive.Trace
import app.tirgumlive.shell.ShellLink
import kotlin.concurrent.thread

/**
 * Pairing with Wireless debugging, once. The code dialog of «Подключить устройство с кодом» closes as soon as
 * Settings goes to the background, so the six digits are typed into this service's notification, over Settings.
 * (The same flow as Shizuku's pairing service.)
 *
 * While it runs it watches mDNS for the pairing port; when the dialog is open the notification asks for the code.
 * On success it starts the shell process right away ([ShellLink.start]).
 */
class PairingService : Service() {
    private var watcher: Adb.Watcher? = null
    @Volatile private var port = -1
    @Volatile private var host = "127.0.0.1"

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.pair_channel), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                setShowBadge(false)
            })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                foreground(searching())
                watch()
            }
            ACTION_REPLY -> {
                val code = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_CODE)?.toString().orEmpty()
                val p = intent.getIntExtra(KEY_PORT, -1)
                val h = intent.getStringExtra(KEY_HOST) ?: host
                foreground(simple(getString(R.string.pair_checking), ""))
                if (p > 0) pair(h, p, code.filter { it.isDigit() }) else watch()
            }
            ACTION_STOP -> finish()
            else -> return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    private fun watch() {
        if (watcher != null) return
        val nsd = getSystemService(NsdManager::class.java) ?: return
        watcher = Adb.Watcher(nsd, Adb.PAIRING) { h, p ->
            if (p == port) return@Watcher
            port = p
            host = h.hostAddress ?: "127.0.0.1"
            Log.i(TAG, "pairing port $host:$p")
            notifyManager().notify(ID, askCode(host, p))
        }.also { it.start() }
    }

    private fun pair(h: String, p: Int, code: String) {
        thread(name = "adb-pair") {
            val result = runCatching { Adb.pair(this, h, p, code) }
            val error = result.exceptionOrNull()
            Trace.event("adb_pair", "ok" to result.isSuccess, "error" to error?.message?.take(200))
            if (error == null) {
                stopWatch()
                notifyManager().notify(ID, simple(getString(R.string.pair_done), getString(R.string.pair_starting)))
                val ok = ShellLink.start(this)
                done(if (ok) simple(getString(R.string.pair_works), getString(R.string.pair_works_text))
                else simple(getString(R.string.pair_no_start), ShellLink.lastError.ifEmpty { getString(R.string.pair_no_start_text) }))
            } else {
                val text = when {
                    Adb.wrongCode(error) -> getString(R.string.pair_wrong)
                    error is java.net.ConnectException -> getString(R.string.pair_closed)
                    else -> error.message ?: error.toString()
                }
                port = -1
                notifyManager().notify(ID, simple(getString(R.string.pair_failed), text, retry = true))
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
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopWatch() {
        watcher?.stop()
        watcher = null
    }

    override fun onDestroy() {
        stopWatch()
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

    private fun searching(): Notification = builder()
        .setContentTitle(getString(R.string.pair_wait))
        .setContentText(getString(R.string.pair_wait_text))
        .addAction(stopAction())
        .build()

    private fun askCode(h: String, p: Int): Notification {
        val input = RemoteInput.Builder(KEY_CODE).setLabel(getString(R.string.pair_digits)).build()
        val reply = PendingIntent.getForegroundService(this, 1,
            Intent(this, PairingService::class.java).setAction(ACTION_REPLY).putExtra(KEY_PORT, p).putExtra(KEY_HOST, h),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return builder()
            .setContentTitle(getString(R.string.pair_ask))
            .setContentText(getString(R.string.pair_ask_text))
            .addAction(Notification.Action.Builder(null, getString(R.string.pair_enter), reply).addRemoteInput(input).build())
            .addAction(stopAction())
            .build()
    }

    private fun simple(title: String, text: String, retry: Boolean = false): Notification = builder()
        .setContentTitle(title)
        .setContentText(text)
        .setStyle(Notification.BigTextStyle().bigText(text))
        .apply { if (retry) addAction(stopAction()) }
        .build()

    private fun stopAction(): Notification.Action = Notification.Action.Builder(null, getString(R.string.cancel),
        PendingIntent.getService(this, 2, Intent(this, PairingService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
    ).build()

    companion object {
        private const val TAG = "TirgumAdb"
        private const val CHANNEL = "adb_pairing"
        private const val ID = 7301
        private const val ACTION_START = "start"
        private const val ACTION_REPLY = "reply"
        private const val ACTION_STOP = "stop"
        private const val KEY_CODE = "code"
        private const val KEY_PORT = "port"
        private const val KEY_HOST = "host"

        fun start(context: Context) {
            context.startForegroundService(Intent(context, PairingService::class.java).setAction(ACTION_START))
        }
    }
}
