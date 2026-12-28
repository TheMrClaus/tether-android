package com.tether.app.ui.inspector

import com.tether.app.protocol.i18n.tr
import org.junit.Assert.assertEquals
import org.junit.Test

/** The English of the inspector sentences that are one template cut at a value: same segments as before. */
class MergedSentencesTest {
    private val value = code("v")

    @Test fun theEnglishSegmentsAreUnchanged() {
        fun cut(template: String, slot: String) = slotted(template, slot, listOf(value))
        assertEquals(listOf(app("Requested "), value, app(", but this is what served it")), cut(tr("Requested {model}, but this is what served it"), "{model}"))
        assertEquals(listOf(app("Declared by the "), value, app(" agent type")), cut(tr("Declared by the {agentType} agent type"), "{agentType}"))
        assertEquals(
            listOf(app("Declared by the "), value, app(" agent type; no served response yet")),
            cut(tr("Declared by the {agentType} agent type; no served response yet"), "{agentType}"),
        )
        assertEquals(listOf(app("Pull request #7 from "), value), cut(tr("Pull request #{number} from {ref}", "number" to "7"), "{ref}"))
        assertEquals(listOf(app("Branched off "), value), cut(tr("Branched off {ref}"), "{ref}"))
        assertEquals(
            listOf(app("Commands: "), value, app(" · Tether support is decided separately")),
            cut(tr("Commands: {names} · Tether support is decided separately"), "{names}"),
        )
        assertEquals(listOf(app("Tools: "), value), cut(tr("Tools: {names}"), "{names}"))
    }
}
