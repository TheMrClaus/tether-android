package com.tether.app.ui.shell

import androidx.compose.ui.test.ExperimentalTestApi
import com.tether.app.client.CreatedReply
import com.tether.app.protocol.reduce.freshTree
import com.tether.app.protocol.tree.JsStr
import com.tether.app.testsupport.runPrefsWrite
import com.tether.app.ui.prefs.LastOpenedSession
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * tth-japi (web d3b6606f): the "+" on block B while a session in block A is the pending target opens
 * the sheet on B and B stays current. The pending id stays set until a row is clicked (a created reply, a
 * link or notification, the restored last chat and a search hit all leave it set); the focus effect must
 * run once per pending target, not again on every current-workspace change.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1200dp-h1000dp-mdpi")
@OptIn(ExperimentalTestApi::class)
class MainShellPlusPendingTargetTest : NavigationBase(1200, 1000) {
    private fun inA() = session("s1").copy(cwd = "/a")

    private fun draftCwd() = (vm.draftComposer.state.value.form["cwd"] as? JsStr)?.value

    private fun seed() {
        client.show(inA(), freshTree())
        launch()
        onOverview()
    }

    private fun settleOnA(pending: Boolean = true) {
        rule.waitUntil(5_000) { vm.currentWorkspace.value == "/a" }
        rule.waitForIdle()
        if (pending) assertEquals("precondition: s1 is still the pending target", "s1", vm.pendingSessionId.value)
    }

    private fun plusOnBOpensOnB() {
        rule.runOnIdle { vm.openDraftIn("/b") }
        rule.waitForIdle()
        assertEquals("draft open", true, vm.draftOpen.value)
        assertEquals("the sheet shows the pressed folder", "/b", draftCwd())
        assertEquals("the pressed block stays current", "/b", vm.currentWorkspace.value)
    }

    @Test fun afterALinkOrNotificationOpenedASession() {
        seed()
        rule.runOnIdle { vm.openSession("s1") }
        settleOnA()
        plusOnBOpensOnB()
    }

    @Test fun afterReturningToASession() {
        seed()
        rule.runOnIdle { vm.returnToSession("s1") }
        settleOnA()
        plusOnBOpensOnB()
    }

    @Test fun afterASearchHit() {
        seed()
        rule.runOnIdle { vm.openSearchHit("s1") }
        settleOnA()
        plusOnBOpensOnB()
    }

    @Test fun afterTheRestoredLastChat() {
        runPrefsWrite { prefs.updatePreferences { it.copy(lastOpenedSession = LastOpenedSession("/a", "s1", "h-s1")) } }
        client.show(inA(), freshTree())
        client.sessions.value = listOf(inA())
        launch()
        // The restore resumes the chat and clears the pending id, so this path needs no once-only guard;
        // it is pinned here so a later change to the restore cannot reintroduce the jump-back.
        settleOnA(pending = false)
        plusOnBOpensOnB()
    }

    @Test fun afterCreatingASession() {
        seed()
        rule.runOnIdle { client.created.value = CreatedReply(inA(), seq = 1L) }
        settleOnA()
        plusOnBOpensOnB()
    }

    /** A NEW pending target after a "+" still focuses its own block (the once-only guard resets per target). */
    @Test fun aSecondLinkAfterPlusStillFocusesItsBlock() {
        client.show(session("s2").copy(cwd = "/c"), freshTree())
        seed()
        rule.runOnIdle { vm.openSession("s1") }
        settleOnA()
        plusOnBOpensOnB()
        rule.runOnIdle { vm.closeDraft(); vm.openSession("s2") }
        rule.waitUntil(5_000) { vm.currentWorkspace.value == "/c" }
        assertEquals("/c", vm.currentWorkspace.value)
    }
}
