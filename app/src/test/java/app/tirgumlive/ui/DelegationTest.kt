package app.tirgumlive.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** MainActivity hands the screens `object: AppActions by core`: every action must reach the core. */
class DelegationTest {
    @Test fun defaultBodiedActionsAreDelegated() {
        val got = mutableListOf<String>()
        val core = object : AppActions {
            override fun shareCall(id: String) { got += "share $id" }
            override fun setPref(name: String, value: String) { got += "pref $name" }
        }
        val activity = object : AppActions by core { override fun toDialer() {} }
        activity.shareCall("b")
        activity.setPref("x", "y")
        assertEquals(listOf("share b", "pref x"), got)
    }
}
