package app.tirgumlive

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings

/**
 * Keeps the process alive during a session or a download, and waits for phone calls once their sound is set up. A ringing call ([CallWatch]) gets the floating
 * «Ответить с Тиргум», a call answered as usual or dialed gets «Перевести» ([Overlay], 0.53.0); a call is translated only
 * through them. A call is seen by the audio mode (MODE_IN_CALL), which needs no permission; its audio comes through
 * the app's own shell process (shell/ShellLink), so the app itself does not record during a call.
 */
class CallService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var audio: AudioManager
    private lateinit var overlay: Overlay
    private lateinit var lock: LockWatch
    private val core get() = App.core
    private var mic = false
    private val listener = AudioManager.OnModeChangedListener { mode -> onMode(mode) }
    private val refresh: () -> Unit = { refresh() }
    private val endLater = Runnable { if (!inCall(audio.mode) && !CallWatch.ringing) core.callEnded() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        audio = getSystemService(AudioManager::class.java)
        overlay = Overlay(this, core)
        lock = LockWatch(this) { core.state.offer }
        channel()
        audio.addOnModeChangedListener(mainExecutor, listener)
        core.listeners += refresh
        Trace.event("call_service", "created" to true, "mode" to audio.mode)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // the notification's buttons, beside the floating one
        when (intent?.action) {
            ACTION_ANSWER -> { core.answerWithTirgum(); return START_STICKY }
            ACTION_TRANSLATE -> { core.translateCall(); return START_STICKY }
        }
        if (intent?.action == ACTION_SAVE_LOG) {
            // from the notification: the journal goes to Downloads, the service goes on as it was
            core.saveLog()
            return START_STICKY
        }
        mic = intent?.getBooleanExtra(EXTRA_MIC, false) == true
        foreground()
        up = this
        if (!needed(this)) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        onMode(audio.mode)
        refresh()
        return START_STICKY
    }

    private fun foreground() {
        val types = if (mic) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        else ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        try {
            startForeground(ID, notification(), types)
        } catch (e: Throwable) {
            // the microphone type only from the front; the special use type always
            Trace.error("foreground", e, "mic" to mic)
            runCatching { startForeground(ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) }
        }
    }

    private fun onMode(mode: Int) {
        if (inCall(mode)) {
            main.removeCallbacks(endLater)
            core.callAudio()
        } else if (core.sessionKind == "call" || core.wanted) {
            // the mode may flicker while a call is put on hold or the route changes: a call ends after a moment
            main.removeCallbacks(endLater)
            main.postDelayed(endLater, 1500)
        }
    }

    private fun refresh() {
        val s = core.state.session
        val draw = Settings.canDrawOverlays(this)
        when {
            core.state.offer != null && draw -> overlay.show(core.state.offer)
            s?.kind == "call" && core.state.overlayOn && draw && !core.activityVisible -> overlay.show(null)
            else -> overlay.hide()
        }
        lock.refresh()
        getSystemService(NotificationManager::class.java).notify(ID, notification())
    }

    private fun channel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, tr(R.string.channel), NotificationManager.IMPORTANCE_LOW).apply {
            description = tr(R.string.channel_hint)
            setShowBadge(false)
        })
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_SCREEN, if (core.state.session != null) "live" else "home")
        }, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val s = core.state.session
        val offer = core.state.offer
        val text = when {
            s?.kind == "call" -> tr(R.string.n_call)
            s?.kind == "mic" -> tr(R.string.n_mic)
            offer == app.tirgumlive.ui.Offer.ANSWER -> tr(R.string.n_answer)
            offer == app.tirgumlive.ui.Offer.START -> tr(R.string.n_no_translation)
            core.state.download?.running == true -> core.state.download!!.let { tr(R.string.pack_notification, (it.done * 100 / it.total).toInt()) }
            else -> tr(R.string.n_wait)
        }
        fun action(what: String) = PendingIntent.getService(this, what.hashCode(), Intent(this, CallService::class.java).setAction(what),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val saveLog = PendingIntent.getService(this, 1, Intent(this, CallService::class.java).setAction(ACTION_SAVE_LOG),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(tr(R.string.app_name))
            .setContentText(if (core.state.recording) text + " · " + tr(R.string.rec_now) else text)
            .setContentIntent(open)
            .apply {
                when (offer) {
                    app.tirgumlive.ui.Offer.ANSWER -> addAction(Notification.Action.Builder(null, tr(R.string.answer), action(ACTION_ANSWER)).build())
                    app.tirgumlive.ui.Offer.START -> addAction(Notification.Action.Builder(null, tr(R.string.translate), action(ACTION_TRANSLATE)).build())
                    // not during a session
                    null -> if (s == null) addAction(Notification.Action.Builder(null, tr(R.string.n_save_log), saveLog).build())
                }
            }
            .setOngoing(true)
            // its button on the lock screen too, where many phones hide the private ones; it names nobody
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
    }

    override fun onDestroy() {
        up = null
        audio.removeOnModeChangedListener(listener)
        core.listeners -= refresh
        overlay.hide()
        lock.stop()
        main.removeCallbacksAndMessages(null)
        Trace.event("call_service", "destroyed" to true)
        super.onDestroy()
    }

    companion object {
        private const val ID = 7
        private const val CHANNEL = "service"
        private const val EXTRA_MIC = "mic"
        private const val ACTION_SAVE_LOG = "save_log"
        private const val ACTION_ANSWER = "answer"
        private const val ACTION_TRANSLATE = "translate"

        private var up: CallService? = null

        /** A session or a download runs, or the call sound was set up, so calls are waited for. */
        private fun needed(context: Context) = App.core.state.let { it.session != null || it.download?.running == true } || app.tirgumlive.adb.Adb.isPaired(context)

        /** Runs the service while something needs it; without that the app has no notification and no process of its own. */
        fun update(context: Context, mic: Boolean = false) {
            if (!needed(context)) {
                up?.let { it.stopForeground(STOP_FOREGROUND_REMOVE); it.stopSelf() }
                return
            }
            val intent = Intent(context, CallService::class.java).putExtra(EXTRA_MIC, mic)
            try {
                context.startForegroundService(intent)
            } catch (e: android.app.ForegroundServiceStartNotAllowedException) {
                // from the background, as after an update: nothing is broken, it starts with the update's own message or the app
                Trace.event("call_service", "start" to "refused in the background")
            } catch (e: Throwable) {
                Trace.error("call_service_start", e)
            }
        }
    }
}
