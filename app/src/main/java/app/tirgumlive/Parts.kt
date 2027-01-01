package app.tirgumlive

/**
 * What the app is made of. The speakerphone trial (-PspeakerCall) hears a call by the microphone alone: nothing of Wireless debugging and
 * of what needs it (the guide, the button over the dialer, the names from the call log), and no reading aloud. Every other build has it all.
 * The call's buttons stay ([CallWatch]), and «Точный» is offered again: on the recordings of two meetings its phrases were far more often right.
 */
object Parts {
    /** The tests change it, so that one run looks at both. */
    @Volatile internal var micCalls = BuildConfig.SPEAKER_CALL
    /** A call's own sound, by the shell process that Wireless debugging starts. */
    val callSound get() = !micCalls
    /** «Озвучка». */
    val voice get() = !micCalls
    /** The switch to «Точный», put away everywhere else ([app.tirgumlive.ui.AppState.exactOffered]). */
    val exact get() = micCalls
}
