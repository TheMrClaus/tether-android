package com.tether.app.protocol.helpers

import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.tree.JsNum
import com.tether.app.protocol.tree.JsStr
import org.junit.Assert.assertEquals
import org.junit.Test

class SpinnerWordsLanguageTest {
    private companion object {
        const val EN_SIZE = 186
        const val SEED_T1 = 138734806L
    }

    private fun pick(run: Double) = SpinnerWords.spinnerWordFor(JsStr("t1"), JsNum(run))

    @Test
    fun englishListAndPicksAreUnchanged() {
        val words = SpinnerWords.SPINNER_WORDS
        assertEquals(EN_SIZE, words.size)
        assertEquals("Accomplishing", words.first())
        assertEquals("Zigzagging", words.last())
        // FNV-1a("t1") plus 47 per run, modulo the English length.
        for (run in listOf(0, 1, 2, 1500)) {
            assertEquals(words[((SEED_T1 + run * 47L) % EN_SIZE).toInt()], pick(run.toDouble()))
        }
    }

    @Test
    fun anotherLanguageIsPickedOverItsOwnLength() {
        val english = SpinnerWords.SPINNER_WORDS.joinToString("|")
        I18n.use(I18n.PT_BR, { text(english, "um|dois|tres") }) {
            assertEquals(listOf("um", "dois", "tres"), SpinnerWords.SPINNER_WORDS)
            for (run in listOf(0, 1, 2, 1500)) {
                assertEquals(SpinnerWords.SPINNER_WORDS[((SEED_T1 + run * 47L) % 3).toInt()], pick(run.toDouble()))
            }
        }
    }
}
