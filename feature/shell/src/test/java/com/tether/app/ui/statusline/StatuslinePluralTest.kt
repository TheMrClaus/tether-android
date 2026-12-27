package com.tether.app.ui.statusline

import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsNull
import com.tether.app.protocol.tree.JsNum
import com.tether.app.protocol.tree.JsObj
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The English of the statusline's counted sentences. */
class StatuslinePluralTest {
    @Test fun commitsAheadAndBehind() {
        assertEquals("In sync with upstream", gitDivergence(0.0, 0.0))
        assertEquals("1 commit ahead upstream", gitDivergence(1.0, 0.0))
        assertEquals("2 commits ahead upstream", gitDivergence(2.0, null))
        assertEquals("1500 commits ahead upstream", gitDivergence(1500.0, null))
        assertEquals("1 commit behind upstream", gitDivergence(0.0, 1.0))
        assertEquals("2 commits behind upstream", gitDivergence(null, 2.0))
        assertEquals("1500 commits ahead, 1 commit behind upstream", gitDivergence(1500.0, 1.0))
    }

    @Test fun tasksComplete() {
        fun todo(total: Double) = JsObj.of(
            "items" to JsArr.EMPTY,
            "activeForm" to JsNull,
            "completed" to JsNum(0.0),
            "total" to JsNum(total),
        )
        assertNull(taskReading(todo(0.0)))
        assertEquals("0 of 1 tasks complete", taskReading(todo(1.0))?.text)
        assertEquals("0 of 2 tasks complete", taskReading(todo(2.0))?.text)
        assertEquals("0 of 1500 tasks complete", taskReading(todo(1500.0))?.text)
    }
}
