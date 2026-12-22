package app.tirgumlive

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.tirgumlive.ui.Offer
import app.tirgumlive.ui.OfferButton

/**
 * «Ответить с Тиргум» and «Перевести» on a locked phone, where Android does not draw the floating button ([Overlay]): the same
 * button as a small see-through window over the lock screen and the dialer. It takes no focus, and touches beside it go to the
 * dialer. It leaves when nothing is offered any more, or once the phone is unlocked.
 */
class LockOffer : ComponentActivity() {
    private val core get() = App.core
    private val main = Handler(Looper.getMainLooper())
    private var offer by mutableStateOf(Offer.ANSWER)
    private var goneAt = 0L

    private val look = object : Runnable {
        override fun run() {
            val now = core.state.offer
            if (now != null) { offer = now; goneAt = 0 } else if (goneAt == 0L) goneAt = android.os.SystemClock.elapsedRealtime()
            // between «rings» and «talks» nothing is offered for a moment
            val over = now == null && android.os.SystemClock.elapsedRealtime() - goneAt > GONE_MS
            if (over || !locked(this@LockOffer)) finish() else main.postDelayed(this, 200)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
        window.setLayout(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT)
        place()
        core.state.offer?.let { offer = it }
        setContent {
            OfferButton(core.state, offer, onPress = { if (offer == Offer.ANSWER) core.answerWithTirgum() else core.translateCall() },
                onDrag = { dy -> y = (y + dy).coerceIn(0, 2400); place() })
        }
        main.post(look)
    }

    private fun place() { window.attributes = window.attributes.apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = Companion.y } }

    override fun onResume() { super.onResume(); front = true; Trace.event("lock_offer", "shown" to offer.name) }
    override fun onPause() { front = false; super.onPause() }
    override fun onDestroy() { main.removeCallbacks(look); super.onDestroy() }

    companion object {
        private const val GONE_MS = 700L
        private var y = 420
        /** It is on top now. */
        @Volatile var front = false
            private set

        fun locked(context: Context): Boolean = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

        fun show(context: Context) {
            runCatching {
                context.startActivity(Intent(context, LockOffer::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
            }.onFailure { Trace.error("lock_offer", it) }
        }
    }
}

/**
 * Keeps [LockOffer] on top while the phone is locked and something is offered: the dialer's own page may come after it and cover it.
 * Android lets the app open it from the background because it may draw over other apps.
 */
class LockWatch(private val context: Context, private val offered: () -> Offer?) {
    private val main = Handler(Looper.getMainLooper())
    private var running = false
    private var tries = 0

    private val tick = object : Runnable {
        override fun run() {
            if (offered() == null) { running = false; return }
            when {
                // the screen off (at the ear) covers it too: that is not the dialer
                !context.getSystemService(PowerManager::class.java).isInteractive -> tries = 0
                !LockOffer.front && LockOffer.locked(context) && Settings.canDrawOverlays(context) && tries < MOST -> { tries++; LockOffer.show(context) }
            }
            main.postDelayed(this, EACH_MS)
        }
    }

    /** What is offered may have changed. On the main thread. */
    fun refresh() {
        if (running || offered() == null) return
        running = true; tries = 0
        main.post(tick)
    }

    fun stop() { main.removeCallbacks(tick); running = false }

    private companion object {
        const val EACH_MS = 1_000L
        /** Then the dialer has won: the notification's button is left. */
        const val MOST = 10
    }
}
