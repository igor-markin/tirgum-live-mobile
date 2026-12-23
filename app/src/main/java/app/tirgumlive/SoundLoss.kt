package app.tirgumlive

/**
 * The call sound was there once and is gone (an update, a restart of the phone), and only the user can bring it back: every screen that
 * matters says so, and the guide opens by itself at the missing step, once for each loss.
 */
class SoundLoss {
    /** Stays while a start is tried, so that the warning does not blink; goes when the sound is back. */
    var lost = false
        private set
    private var guided = false

    /** [needsUser]: the app cannot bring it back alone ([app.tirgumlive.shell.ShellLink.needsUser]). */
    fun look(access: CallAudio.State, needsUser: Boolean) {
        if (access == CallAudio.State.READY || access == CallAudio.State.NOT_PAIRED) { lost = false; guided = false }
        else if (needsUser) lost = true
    }

    /** True once: open the guide now. [free]: the app is in front, and nobody is in a call or reading one that just ended. */
    fun guide(free: Boolean): Boolean {
        if (!lost || guided || !free) return false
        guided = true
        return true
    }
}
