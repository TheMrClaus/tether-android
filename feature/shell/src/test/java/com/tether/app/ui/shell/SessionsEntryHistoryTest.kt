package com.tether.app.ui.shell

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.tether.app.protocol.reduce.freshTree
import com.tether.app.testsupport.runPrefsWrite
import com.tether.app.ui.MainShell
import com.tether.app.ui.theme.TetherTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ta-3qyc through MainShell's navigateTo (dashboard.tsx:2190): what a pushed Sessions entry names, read from the saved view
 * history. The clock is held over the press, so the entry is read as pushed, before the shell's `replaceState` effect.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1200dp-h1000dp-mdpi")
@OptIn(ExperimentalTestApi::class)
class SessionsEntryHistoryTest : NavigationBase(1200, 1000) {
    private val registry = SaveableStateRegistry(null) { true }

    private fun launchSaving() = rule.setContent {
        TetherTheme { CompositionLocalProvider(LocalWindowInfo provides window, LocalSaveableStateRegistry provides registry) { MainShell(vm, prefs) } }
    }

    private fun pushedByPressingSessions(): ViewHistory {
        rule.onNodeWithTag(ShellTags.nav(TopBarDestination.Overview)).performClick()
        onOverview()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag(ShellTags.nav(TopBarDestination.Sessions)).performClick()
        val saved = rule.runOnUiThread {
            registry.performSave().values.flatten().mapNotNull { (it as? State<*>)?.value as? String }.single { it.startsWith("sessions") }
        }
        rule.mainClock.autoAdvance = true
        return ViewHistory.decode(saved)
    }

    @Test fun anUnlistedActiveChatWithNothingPendingIsNotNamed() {
        // An ended chat with "Show ended sessions" off is not listed.
        runPrefsWrite { prefs.setShowEnded(null, false) }
        client.show(session("s1", status = "exited"), freshTree())
        vm.selectSession("s1")
        launchSaving()
        awaitTag(ShellTags.nav(TopBarDestination.Sessions))
        val pushed = pushedByPressingSessions()
        assertEquals("precondition: still the active chat", "s1", vm.activeId.value)
        assertNull("precondition: nothing pending", vm.pendingSessionId.value)
        assertNull("an unlisted chat is not on screen, so the entry names none", pushed.session)
    }

    @Test fun theChatOnScreenIsNamedWhileAnotherIsPending() {
        client.show(session("s1"), freshTree())
        vm.selectSession("s1")
        launchSaving()
        awaitTag(ShellTags.WorkspaceHeader)
        rule.runOnIdle { vm.openSession("later") }
        rule.waitForIdle()
        val pushed = pushedByPressingSessions()
        assertEquals("precondition: another chat is pending", "later", vm.pendingSessionId.value)
        assertEquals("s1", pushed.session)
    }
}
