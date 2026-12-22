package app.tirgumlive.live

import org.junit.Assert.assertEquals
import org.junit.Test

/** Which words and phrases are marked «? не точно». */
class DoubtTest {
    /** «word» is heard well, «word~2.4» with the mean log-probability −2.4. */
    private fun doubt(text: String) = Doubt.of(text.split(' ').map { t ->
        Word(t.substringBefore('~'), 0.0).apply { tokens = 2; logProb = -2 * (t.substringAfter('~', "0.3").toDouble()) }
    })

    @Test fun clearSpeech() = assertEquals(Doubt.NONE, doubt("אני אגיע מחר בבוקר"))
    @Test fun oneBadWordIsMarkedAlone() = assertEquals(Doubt(setOf(1), false), doubt("אני אגיע~2.4 מחר בבוקר"))
    @Test fun aBadPhrase() = assertEquals(Doubt(setOf(0, 2), true), doubt("אני~2 אגיע~0.9 מחר~2.1"))
    @Test fun noScores() = assertEquals(Doubt.NONE, Doubt.of(listOf(Word("שלום", 0.0))))

    /** The rules spell a known option and its «please press» right: what the recognizer wrote there says nothing. */
    @Test fun aMenuOptionTheAppKnows() = assertEquals(Doubt.NONE, doubt("למוקד~2 התפתחות~2 הילב~3 אנא~2 כישו~3 3,"))
    /** A wrong number is a wrong button: it is never hidden. */
    @Test fun itsNumberInDoubt() = assertEquals(Doubt(setOf(5), true), doubt("למוקד התפתחות הילד, אנא הקישו 3~1.8"))
    @Test fun anotherMenu() = assertEquals(Doubt(setOf(0, 1), true), doubt("לבירור~2 יתרה~2 בחשבון אנא~3 כישו~3 1."))
}
