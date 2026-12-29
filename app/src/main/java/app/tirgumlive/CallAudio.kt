package app.tirgumlive

import android.content.Context
import android.media.MediaRecorder
import android.os.ParcelFileDescriptor
import app.tirgumlive.shell.ShellLink
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** True while the phone is in a call: MODE_IN_CALL, or MODE_CALL_REDIRECT (5) on builds that still report it. */
fun inCall(mode: Int): Boolean = mode == android.media.AudioManager.MODE_IN_CALL || mode == 5

/**
 * App side of call audio: the app's own shell process ([ShellLink], started over Wireless debugging) and its
 * [ICallAudio] binder.
 */
class CallAudio(private val context: Context) {
    enum class State { NOT_PAIRED, OFF, STARTING, READY }

    @Volatile var lastError: String = ""
        private set
    @Volatile private var allowedFor: ICallAudio? = null

    init {
        ShellLink.listeners += {
            val s = ShellLink.service
            if (s != null && allowedFor?.asBinder() != s.asBinder()) {
                allowedFor = s
                Thread { allowCallControl(s) }.start()
            }
        }
    }

    private val service: ICallAudio? get() = ShellLink.service?.takeIf { it.asBinder().pingBinder() }

    fun state(): State = when (ShellLink.state(context)) {
        ShellLink.State.READY -> State.READY
        ShellLink.State.STARTING -> State.STARTING
        ShellLink.State.NOT_PAIRED -> State.NOT_PAIRED
        ShellLink.State.OFF -> State.OFF
    }

    /** Why the last start failed, for the setup screen. */
    val startError: String get() = ShellLink.lastError

    /** Starts the shell process if it should run and does not (at most once a minute; [force]: now; [asked]: the user pressed it). */
    fun bind(force: Boolean = false, asked: Boolean = false) = ShellLink.kick(context, force, asked)

    /**
     * Opens the other side's voice of the current call (VOICE_DOWNLINK, as the desktop's phone mode),
     * falling back to both sides (VOICE_CALL); [both]: that one first, when the other gave only silence. Any thread except main; waits up to 5 s for the service.
     */
    fun open(both: Boolean = false): CallStream? {
        val s = service ?: run {
            val came = CountDownLatch(1)
            val listener: () -> Unit = { if (service != null) came.countDown() }
            ShellLink.listeners += listener
            try {
                ShellLink.kick(context)
                came.await(5, TimeUnit.SECONDS)
            } finally {
                ShellLink.listeners -= listener
            }
            service
        } ?: run {
            lastError = tr(R.string.call_sound_off, ShellLink.lastError)
            return null
        }
        return try {
            for (source in listOf(MediaRecorder.AudioSource.VOICE_DOWNLINK, MediaRecorder.AudioSource.VOICE_CALL).let { if (both) it.reversed() else it }) {
                val fd = s.start(source)
                if (fd != null) { opened(source, null); return CallStream(s, fd, source) }
                lastError = s.info()
                opened(source, lastError)
            }
            null
        } catch (e: Throwable) {
            lastError = e.toString()
            null
        }
    }

    private var lastOpened = ""
    /** For the journal; the same again (a try every second) is not repeated. */
    private fun opened(source: Int, error: String?) {
        val now = "$source $error"
        if (now == lastOpened && error != null) return
        lastOpened = now
        Trace.event("call_open", "source" to if (source == MediaRecorder.AudioSource.VOICE_DOWNLINK) "downlink" else "call", "ok" to (error == null), "error" to error?.take(200))
    }

    /**
     * My own voice in the current call (VOICE_UPLINK) beside the other side's, for the call recording; null when
     * Android does not give a second call recording. Any thread except main.
     */
    fun openSecond(): CallStream? {
        val s = service ?: return null
        return try {
            val fd = s.startSecond(MediaRecorder.AudioSource.VOICE_UPLINK)
            if (fd == null) {
                lastError = s.info()
                null
            } else CallStream(s, fd, MediaRecorder.AudioSource.VOICE_UPLINK, slot = 1)
        } catch (e: Throwable) {
            lastError = e.toString()
            null
        }
    }

    /** Presses one digit in the call through the dialer in front: true when the key went out (not that it was heard). */
    fun key(digit: Char): Boolean {
        val code = when (digit) {
            in '0'..'9' -> android.view.KeyEvent.KEYCODE_0 + (digit - '0')
            '*' -> android.view.KeyEvent.KEYCODE_STAR
            '#' -> android.view.KeyEvent.KEYCODE_POUND
            else -> return false
        }
        val s = service ?: return false
        return try {
            s.key(code) == 0
        } catch (e: Throwable) {
            lastError = e.toString()
            false
        }
    }

    /** Mutes or unmutes the phone's microphone in the shell process (without Telecom): the state after, or why not. */
    fun micMute(on: Boolean): String {
        val s = service ?: return "нет служебного процесса"
        val out = runCatching { s.micMute(on) }.getOrElse { "binder: ${it.message}" }
        Trace.event("call_mic_mute", "on" to on, "result" to out)
        return out
    }

    val isConnected: Boolean get() = service != null

    /** Asks the shell to let [CallWatch] follow calls: Telecom binds it from the next call on. */
    private fun allowCallControl(s: ICallAudio) {
        val out = try { s.allowCallControl(context.packageName) } catch (e: Throwable) { "error: $e" }
        Trace.event("call_control", "result" to out)
    }
}

/** PCM from the shell process; read() fills whole 100 ms blocks. */
class CallStream(private val service: ICallAudio, fd: ParcelFileDescriptor, val source: Int, private val slot: Int = 0) : AudioInput {
    private val input = ParcelFileDescriptor.AutoCloseInputStream(fd)
    private val bytes = ByteArray(AudioInput.RATE / 10 * 2)
    private var checked = 0L
    @Volatile private var silent = false

    override val label: String
        get() = when (source) {
            MediaRecorder.AudioSource.VOICE_DOWNLINK -> "звонок, голос собеседника"
            MediaRecorder.AudioSource.VOICE_UPLINK -> "звонок, мой голос"
            else -> "звонок, обе стороны"
        }

    @Volatile private var closed = false

    override fun read(out: ShortArray): Int {
        var got = 0
        while (got < bytes.size) {
            // closed under the read when the session stops: the end of the stream, not an error
            val n = try { input.read(bytes, got, bytes.size - got) } catch (e: java.io.IOException) { -1 }
            if (n < 0) return if (got == 0) -1 else got / 2
            got += n
        }
        val samples = got / 2
        for (i in 0 until samples) {
            out[i] = ((bytes[2 * i].toInt() and 0xFF) or (bytes[2 * i + 1].toInt() shl 8)).toShort()
        }
        return samples
    }

    override val silenced: Boolean
        get() {
            val now = System.currentTimeMillis()
            if (now - checked > 1000) {
                checked = now
                silent = try {
                    service.silenced() == 1
                } catch (_: Throwable) {
                    false
                }
            }
            return silent
        }

    /** Once: a second close (the loop's own after stop() closed it) must not stop a stream the next session opened. */
    override fun close() {
        synchronized(this) {
            if (closed) return
            closed = true
        }
        try {
            if (slot == 1) service.stopSecond() else service.stop()
        } catch (_: Throwable) {
        }
        try {
            input.close()
        } catch (_: Throwable) {
        }
    }
}
