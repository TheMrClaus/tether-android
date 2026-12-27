package com.tether.app.ui.update

import com.tether.app.client.UpdateView
import org.junit.Assert.assertEquals
import org.junit.Test

/** W127: the English of the update entry's whole sentences. */
class UpdateEntrySentenceTest {

    @Test
    fun doneNamesTheVersionOrSaysTheNewOne() {
        val named = TopbarUpdate.of(TopbarUpdateFixtures.doneState)!!
        assertEquals("Tether v0.2.36. Updated to v0.2.36. Reload to finish", named.label)
        val unnamed = TopbarUpdate.of(TopbarUpdateFixtures.doneState.copy(view = UpdateView.Done(null, 15L, "u1")))!!
        assertEquals("Tether v0.2.36. Updated to the new version. Reload to finish", unnamed.label)
    }

    @Test
    fun hintsKeepTheirEnglish() {
        assertEquals("Update available", TopbarUpdate.of(TopbarUpdateFixtures.availableState)!!.hint)
        assertEquals("Update running", TopbarUpdate.of(TopbarUpdateFixtures.runningState)!!.hint)
        assertEquals("Updated, reload to finish", TopbarUpdate.of(TopbarUpdateFixtures.doneState)!!.hint)
        assertEquals("Update failed", TopbarUpdate.of(TopbarUpdateFixtures.failedState)!!.hint)
        assertEquals("Version details", TopbarUpdate.of(TopbarUpdateFixtures.currentState)!!.hint)
    }
}
