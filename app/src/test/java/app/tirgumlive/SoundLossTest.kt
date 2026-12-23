package app.tirgumlive

import app.tirgumlive.CallAudio.State.NOT_PAIRED
import app.tirgumlive.CallAudio.State.OFF
import app.tirgumlive.CallAudio.State.READY
import app.tirgumlive.CallAudio.State.STARTING
import app.tirgumlive.shell.ShellMain
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** 23.12: after an update the call sound was gone, and the call's screen promised a translation. */
class SoundLossTest {
    @get:Rule val folder = TemporaryFolder()
    private val s = SoundLoss()

    @Test fun theGuideOpensOnceForEachLoss() {
        s.look(OFF, needsUser = false)
        assertFalse("the app may still bring it back alone", s.lost)
        s.look(OFF, needsUser = true)
        assertTrue(s.lost)
        assertFalse("not in a call", s.guide(free = false))
        assertTrue(s.guide(free = true))
        s.look(STARTING, needsUser = false); s.look(OFF, needsUser = true)
        assertTrue("the warning does not blink", s.lost)
        assertFalse("closed by the user: not again for the same loss", s.guide(free = true))
        s.look(READY, needsUser = false)
        assertFalse(s.lost)
        s.look(OFF, needsUser = true)
        assertTrue("a new loss", s.guide(free = true))
    }

    @Test fun whoNeverConnectedItIsNotAsked() {
        s.look(NOT_PAIRED, needsUser = false)
        assertFalse(s.lost); assertFalse(s.guide(free = true))
    }

    @Test fun theHelperSeesThatTheAppIsGone() {
        fun process(pid: Int, name: String) = File(folder.root, "$pid").run { mkdir(); File(this, "cmdline").writeText(name + "\u0000") }
        process(10, "a.b"); process(11, "other.app")
        assertTrue(ShellMain.isRunning(10, "a.b", folder.root))
        assertFalse("ended", ShellMain.isRunning(12, "a.b", folder.root))
        assertFalse("its number went to another", ShellMain.isRunning(11, "a.b", folder.root))
        assertTrue("an app that does not say its number", ShellMain.isRunning(0, "a.b", folder.root))
    }
}
