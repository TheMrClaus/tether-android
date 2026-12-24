package com.tether.app.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** v194: the typed text of a dialog no turn owns, across a save and restore. */
class DialogTextStoreTest {
    private fun restored(store: CardStateStore) = CardStateStore.decode(store.encode())

    @Test fun aTypedTextSurvivesASaveAndRestore() {
        val store = CardStateStore().apply { setDialogText("card/0", "  kept\nas typed ") }
        assertEquals("  kept\nas typed ", restored(store).dialogText("card/0"))
    }

    @Test fun aClosedPromptsTextIsDroppedAndARestoredOneWaitsForItsProjection() {
        val store = CardStateStore().apply { setDialogText("a/0", "first"); setDialogText("b/0", "second") }
        val back = restored(store)
        back.openDialogs("s1", emptySet())
        assertEquals("never seen open here, so kept", "first", back.dialogText("a/0"))
        back.openDialogs("s1", setOf("a", "b"))
        back.openDialogs("s2", emptySet())
        back.openDialogs("s1", setOf("b"))
        assertNull(back.dialogText("a/0"))
        assertEquals("second", back.dialogText("b/0"))
    }

    @Test fun theOpenPromptsTextIsSavedBeforeANewerOneThatTakesTheBudget() {
        val big = "x".repeat(CardStateStore.MAX_OTHER_TOTAL)
        val store = CardStateStore().apply {
            openDialogs("s1", setOf("open"))
            setDialogText("open/0", "typed")
            setDialogText("other/0", big)
        }
        val back = restored(store)
        assertEquals("typed", back.dialogText("open/0"))
        assertNull(back.dialogText("other/0"))
    }

    @Test fun withNothingOpenTheNewestWrittenIsSavedFirstAndTheOrderHolds() {
        val half = "x".repeat(CardStateStore.MAX_OTHER_TOTAL / 2)
        val store = CardStateStore().apply {
            setDialogText("a/0", half)
            setDialogText("b/0", half)
            setDialogText("c/0", "typed last")
        }
        val twice = restored(restored(store))
        assertEquals("typed last", twice.dialogText("c/0"))
        assertEquals(half, twice.dialogText("b/0"))
        assertNull(twice.dialogText("a/0"))

        // A new large text after a restore leaves room for one half: the newest of the restored ones, "c", keeps its place.
        val back = restored(store).apply { setDialogText("d/0", half) }
        val after = restored(back)
        assertEquals("typed last", after.dialogText("c/0"))
        assertNull(after.dialogText("b/0"))
    }
}
