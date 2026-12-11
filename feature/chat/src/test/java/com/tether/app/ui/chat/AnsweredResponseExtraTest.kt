package com.tether.app.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** tth-jlci.13: an "Other" answer is shown once on the answered card (port of the web `answeredResponseExtra`). */
class AnsweredResponseExtraTest {
    private fun view(response: String?, vararg answers: String?) =
        AnsweredView("r", "t", answers.mapIndexed { i, a -> AnsweredItemView(null, "Q$i", a) }, response)

    @Test fun anOtherAnswerEqualToTheResponseIsShownOnce() {
        assertNull(answeredResponseExtra(view("me@example.com", "me@example.com")))
    }

    @Test fun aResponseLineNoAnswerContainsStaysShown() {
        assertEquals("unrelated line", answeredResponseExtra(view("typed\nunrelated line", "A, typed")))
    }

    @Test fun multiQuestionAnswersAllCover() {
        assertNull(answeredResponseExtra(view("typed text\nother words", "Drop it, typed text", "other words")))
    }

    @Test fun emptyItemAnswersKeepTheWholeResponseAndBlankLinesGo() {
        assertEquals("a\nb", answeredResponseExtra(view("a\n\nb", null)))
        assertNull(answeredResponseExtra(view(null, "x")))
    }
}
