package com.tether.app.ui.chat

import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.JsObj
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v179 (chat-view.tsx:931-982, 4387): a compaction note follows the block it names; anything else keeps the end-of-turn row. */
class CompactionPlacementTest {
    private fun obj(json: String) = JsCodec.parse(json) as JsObj

    @Test fun aNoteFollowsItsBlockAndAnUnknownOrNullAnchorStaysTrailing() {
        val turn = obj(
            """{"blocksById":{"a":{"blockId":"a"},"b":{"blockId":"b"}},
               "compactions":[{"itemId":"c1","afterBlockId":"a"},{"itemId":"c2","afterBlockId":null},{"itemId":"c3","afterBlockId":"gone"},{"itemId":"c4"}]}""",
        )
        val place = placeCompactions(turn)
        assertEquals(listOf("c1"), place.byBlock["a"]!!.map { it.itemId })
        assertEquals(listOf("c2", "c3", "c4"), place.trailing.map { it.itemId })
        assertEquals(setOf("a"), place.anchors)
    }

    @Test fun anAnchoredToolBlockEndsItsGroup() {
        val blocks = mapOf(
            "t1" to obj("""{"blockId":"t1","kind":"tool","name":"Read","done":true}"""),
            "t2" to obj("""{"blockId":"t2","kind":"tool","name":"Read","done":true}"""),
            "t3" to obj("""{"blockId":"t3","kind":"tool","name":"Read","done":true}"""),
        )
        val ids = listOf("t1", "t2", "t3")
        val plain = segmentBlocks(ids) { blocks[it] }
        assertEquals(1, plain.size)
        val split = segmentBlocks(ids, setOf("t2")) { blocks[it] }
        assertEquals(2, split.size)
        assertTrue(split[0] is ActivitySegment.Group)
        assertEquals(listOf("t1", "t2"), (split[0] as ActivitySegment.Group).blockIds)
    }
}
