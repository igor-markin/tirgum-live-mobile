package app.tirgumlive.live

/**
 * The switches of the app, and the fixed values of the phone mode ([app.tirgumlive.PhoneEngine], back in 0.55.0;
 * on the Mac the server has its own). Every switch is read when it is used; each change goes to the journal ("settings").
 */
object LiveSettings {
    /** Phone menus («… הקישו 2»): the menu strip of a call reads the digits out of the Mac's phrases. */
    var menu: Boolean
        get() = MenuWords.enabled
        set(value) { MenuWords.enabled = value }

    /** Up to +20 dB for a quiet microphone, with a limiter ([MicGain], 0.35.0; on the way to the Mac always +20); read for every chunk. */
    @Volatile var micGain = true

    /** A trial build only (-Ptinyasr), and on there until switched off: tinyasr hears the Hebrew instead of zipformer; read when a session starts. */
    @Volatile var tinyEar = app.tirgumlive.BuildConfig.TINYASR

    // ---- the phone mode: the values it had in 0.37.0, no switches (the two `var`s are set by tests only)

    /**
     * Seconds the first untranslated word may wait before a call covers it. A call is quick, so every
     * word is translated as soon as it is heard; 3 s, from the days of a slower model, only kept the reader waiting.
     */
    @Volatile var deadline = 0.0
    /** Seconds of quiet that end a phrase of a meeting ([app.tirgumlive.PhoneEngine]). */
    @Volatile var meetingPause = 1.0
    /** Cores the model of «Точный» takes. */
    @Volatile var exactThreads = 6
    /** A day or a number the Hebrew did not say is taken out of the translation. */
    const val weekdays = true
    const val numbers = true
    /** Genders through English ([Gender]); the translation is read by a man. */
    const val gender = true
    const val me = "m"
    /** Cores of each matrix multiply of the translator: on the Pixel 4 were 1.7× faster than 1, 6 slower than 4. */
    const val mtThreads = 4
    /** Each draft translates the open sentence from its start and takes the place of the one before. */
    @Volatile var draftWhole = true
    @Volatile var drafts = true
    /** After this many seconds of speech a pause ends the phrase at once. */
    const val SPLIT_AT = 5.0
    /** A long phrase without a pause is cut at a comma after this many seconds (not a menu item: it ends with its button). */
    const val COMMA_AT = 8.0
    /** Speech with neither a pause nor a comma is cut here, so that a card cannot grow for ever. */
    const val SPLIT_MAX = 16.0
    /** A sentence of so few words («כן.», «חדש.») goes on in the same card when the next one follows at once. */
    const val SHORT_WORDS = 2
    /** A closed card is translated once more as a whole. */
    const val finalPass = true
    /** Earlier sentences given to the translator: Bergamot takes none. */
    const val context = 0

    fun snapshot(): Map<String, Any?> = mapOf("menu" to menu, "mic_gain" to micGain, "tiny_ear" to tinyEar)

    /** Sets one switch by its journal name; false for an unknown name or value (also a switch of 0.37 and before). */
    fun set(name: String, value: String): Boolean {
        when (name) {
            "menu" -> menu = value.toBooleanStrictOrNull() ?: return false
            "mic_gain" -> micGain = value.toBooleanStrictOrNull() ?: return false
            "tiny_ear" -> tinyEar = value.toBooleanStrictOrNull() ?: return false
            else -> return false
        }
        return true
    }
}
