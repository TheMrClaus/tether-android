package com.tether.app.ui.chat

import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.JsObj
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ACTROW-a M2 (the item carries `denied` / `turnOpen`) and the group's default-open rule (chat-view.tsx:1024-1030). */
class ChatItemsActrowTest {
    private fun items(f: ChatFixtures.Folded) = buildChatItems(f.projection, f.tree, showThinking = true, zone = ChatFixtures.zone, groupOpen = { _, _ -> true })

    @Test fun aDeniedBlocksItemCarriesDeniedAndTheSameBlockWithoutADenialDoesNot() {
        val blocks = items(ActivityFixtures.kinds).filterIsInstance<ChatItem.Block>().associateBy { it.block.blockId }
        assertTrue("k3 carries its denial", blocks.getValue("k3").denied)
        assertFalse("k2 has none", blocks.getValue("k2").denied)
        assertFalse(blocks.getValue("k1").denied)
    }

    @Test fun aBlockOfADoneTurnIsNotTurnOpenAndOneOfARunningTurnIs() {
        val done = items(ToolFixtures.tools).filterIsInstance<ChatItem.Block>().filter { it.block.kind == "tool" }
        assertTrue(done.isNotEmpty() && done.none { it.turnOpen })
        val open = items(ActivityFixtures.runningCommand).filterIsInstance<ChatItem.Block>().filter { it.block.kind == "tool" }
        assertTrue(open.isNotEmpty() && open.all { it.turnOpen })
    }

    private fun tool(json: String) = JsCodec.parse(json) as JsObj

    @Test fun aDoneGroupHoldingAnImageOutputToolIsOpenByDefaultAndACodexFileChangeGroupIsClosed() {
        val img = """[{"type":"image","source":{"type":"base64","media_type":"image/png","data":"AAAA"}}]"""
        // a sub-agent's tool entry carries the picture: the group (its member is not a media block itself) opens
        val withMedia = tool("""{"kind":"tool","name":"Agent","done":true,"output":"ok","subagent":{"order":["a"],"entries":{"a":{"kind":"tool","output":$img}}}}""")
        val plain = tool("""{"kind":"tool","name":"Bash","done":true,"output":"ok"}""")
        assertTrue(groupOpenByDefault(listOf(plain, withMedia)))
        assertFalse(groupOpenByDefault(listOf(plain)))
        val fileChange = tool("""{"kind":"tool","name":"file_change","done":true,"input":{"changes":[{"path":"/a","kind":"update","diff":"+x"}]}}""")
        assertFalse("the Codex file_change forced-open rule is gone", groupOpenByDefault(listOf(fileChange)))
        assertTrue(groupOpenByDefault(listOf(tool("""{"kind":"tool","name":"Bash","done":false}"""))))
    }
}
