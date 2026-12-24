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

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        core.refreshAll()
        if (granted) afterMic?.invoke() else core.state.note = tr(R.string.no_mic)
        afterMic = null
    }
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { core.refreshAll() }

    private val actions = object : AppActions by App.core {
        override fun requestMic() {
            afterMic = null
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }

        override fun startMic() {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) core.startMic()
            else {
                afterMic = { core.startMic() }
                micPermission.launch(Manifest.permission.RECORD_AUDIO)
            }
        }

        override fun requestCallLog() = permission.launch(Manifest.permission.READ_CALL_LOG)
        override fun requestNotifications() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        core.sendToBack = { moveTaskToBack(true) }
        core.mail = { startActivity(it) }
        window.addOnFrameMetricsAvailableListener({ _, m, _ -> SessionStats.frame(m.getMetric(android.view.FrameMetrics.TOTAL_DURATION) / 1_000_000) },
            android.os.Handler(android.os.Looper.getMainLooper()))
        core.shareText = { text ->
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }, tr(R.string.txt_title)))
        }
        core.shareFile = { uri, mime, title ->
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }, title))
        }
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
        if (core.sendToBack != null) core.sendToBack = null
        core.shareText = null
        core.mail = null
        core.shareFile = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_SCREEN = "screen"

        /** Opens the app on a screen, from a notification. */
        fun open(context: Context, screen: String): PendingIntent = PendingIntent.getActivity(context, screen.hashCode(),
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(EXTRA_SCREEN, screen),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
