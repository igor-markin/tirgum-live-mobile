package app.tirgumlive

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import app.tirgumlive.adb.PairingService
import app.tirgumlive.adb.PhoneSettings
import app.tirgumlive.ui.AppActions
import app.tirgumlive.ui.TirgumApp

/**
 * Tirgum's window: the screens of ui/ over the process's [Core]. It only asks Android for what the screens
 * need (permissions, the overlay setting, Wireless debugging, the share sheet); calls and models live in [Core] and
 * [CallService], so a call is translated with this window closed too.
 */
class MainActivity : ComponentActivity() {
    private val core get() = App.core
    private var afterMic: (() -> Unit)? = null
    /** The permission asked for now, and when: Android refuses at once, with no window, one that was denied twice. */
    private var asked: Pair<String, Long>? = null

    private fun ask(launcher: androidx.activity.result.ActivityResultLauncher<String>, name: String) {
        asked = if (shouldShowRequestPermissionRationale(name)) null else name to android.os.SystemClock.elapsedRealtime()
        launcher.launch(name)
    }

    /** Refused with no window: the only way left is the phone's Settings. */
    private fun answered(granted: Boolean) {
        val (name, at) = asked ?: return
        asked = null
        if (granted || shouldShowRequestPermissionRationale(name) || android.os.SystemClock.elapsedRealtime() - at > NO_WINDOW_MS) return
        Trace.event("permission", "state" to "settings")
        val page = if (name == Manifest.permission.POST_NOTIFICATIONS) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
        runCatching { startActivity(page) }.onFailure { Trace.error("permission", it) }
    }

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        core.refreshAll()
        answered(granted)
        if (granted) afterMic?.invoke() else core.state.note = tr(R.string.no_mic)
        afterMic = null
    }
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> core.refreshAll(); answered(granted) }

    private val actions = object : AppActions by App.core {
        override fun requestMic() {
            afterMic = null
            ask(micPermission, Manifest.permission.RECORD_AUDIO)
        }

        override fun startMic() {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) core.startMic()
            else {
                afterMic = { core.startMic() }
                ask(micPermission, Manifest.permission.RECORD_AUDIO)
            }
        }

        override fun requestCallLog() = ask(permission, Manifest.permission.READ_CALL_LOG)
        override fun requestNotifications() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ask(permission, Manifest.permission.POST_NOTIFICATIONS)
            else runCatching { startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) }
        }

        override fun requestOverlay() {
            runCatching { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
        }

        override fun pairCallAccess() {
            runCatching { PairingService.start(this@MainActivity) }
                .onFailure { core.state.note = tr(R.string.pair_not_started, it.message.orEmpty()) }
            PhoneSettings.wirelessPages(this@MainActivity).firstOrNull { runCatching { startActivity(it) }.isSuccess }
                .also { Trace.event("pair_guide", "opened" to (it?.action ?: "nothing")) }
        }

        override fun openWifi() { runCatching { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) } }
        override fun openAboutPhone() {
            runCatching { startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) }
                .onFailure { runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) } }
        }

        override fun unlock() {
            getSystemService(android.app.KeyguardManager::class.java).requestDismissKeyguard(this@MainActivity,
                object : android.app.KeyguardManager.KeyguardDismissCallback() { override fun onDismissSucceeded() = core.lookLock() })
        }

        override fun toDialer() {
            moveTaskToBack(true)
        }
    }

    override fun attachBaseContext(base: Context) {
        shown = Lang.code(base)
        super.attachBaseContext(Lang.wrap(base))
    }

    /** The language this window was made in: another choice makes it anew. */
    private var shown = ""
    private val language: () -> Unit = { if (core.state.lang != shown) recreate() }

    private val keepScreen: () -> Unit = {
        if (core.state.session != null) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // the call's translation over the lock screen, as the dialer is; not the rest of the app
        setShowWhenLocked(core.state.session?.kind == "call")
    }

    // what [Core] can do only through a window
    private val toBack: () -> Unit = { moveTaskToBack(true) }
    private val mail: (Intent) -> Unit = { startActivity(it) }
    private val shareText: (String) -> Unit = { text ->
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }, tr(R.string.txt_title)))
    }
    private val shareFile: (Uri, String, String) -> Unit = { uri, mime, title ->
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, title))
    }

    /** The window in front serves [Core]: another one may have been closed since. */
    private fun serve() { core.sendToBack = toBack; core.mail = mail; core.shareText = shareText; core.shareFile = shareFile }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        serve()
        window.addOnFrameMetricsAvailableListener({ _, m, _ -> SessionStats.frame(m.getMetric(android.view.FrameMetrics.TOTAL_DURATION) / 1_000_000) },
            android.os.Handler(android.os.Looper.getMainLooper()))
        core.listeners += keepScreen
        core.listeners += language
        val start = when {
            intent?.getStringExtra(EXTRA_SCREEN) == "live" -> "live"
            intent?.getStringExtra(EXTRA_SCREEN) == "pair" -> "pair"
            // the first run: nothing works before a pack is here
            core.state.place == "phone" && !core.state.phoneReady -> "packs"
            !core.setupWasDone && !core.state.ready -> "setup"
            else -> "home"
        }
        core.lookLock()
        setContent { TirgumApp(core.state, actions, start) }
        CallService.update(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_SCREEN)?.let { core.state.route = it }
    }

    override fun onResume() {
        super.onResume()
        serve()
        core.lookLock()
        core.refreshAll()
        core.activityVisible = true
        CallService.update(this)      // in front Android may give the microphone it refused in the background
        core.tryCallSound()
        keepScreen()
    }

    override fun onStop() {
        MicCheck.stop()         // in the background Android silences the microphone
        // the screen went off: the next picture may be over the lock screen
        if (!getSystemService(android.os.PowerManager::class.java).isInteractive) core.state.locked = true
        super.onStop()
    }

    override fun onPause() {
        core.activityVisible = false
        super.onPause()
    }

    override fun onDestroy() {
        core.listeners -= keepScreen
        core.listeners -= language
        // a second window closed must not take these from the first
        if (core.sendToBack === toBack) core.sendToBack = null
        if (core.shareText === shareText) core.shareText = null
        if (core.mail === mail) core.mail = null
        if (core.shareFile === shareFile) core.shareFile = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_SCREEN = "screen"
        /** Nobody reads and answers a window faster. */
        private const val NO_WINDOW_MS = 400L

        /** Opens the app on a screen, from a notification. */
        fun open(context: Context, screen: String): PendingIntent = PendingIntent.getActivity(context, screen.hashCode(),
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(EXTRA_SCREEN, screen),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
