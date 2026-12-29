package com.tether.app.protocol.reduce

import com.tether.app.protocol.SessionCommandOption
import com.tether.app.protocol.model.CliCommand
import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsNum
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * W129: the composer column of tether tests/slash-client-server.test.mjs (the web composer against the server's rule), over
 * the same rows as they arrive on the wire (no `args`, a row with a reason is not supported).
 */
class SlashMenuTest {
    private fun row(name: String, aliases: List<String>? = null, reason: String? = null) =
        SessionCommandOption(name, "", null, aliases, supported = reason == null, unavailableReason = reason)

    private val wire = listOf(
        row("greet", listOf("hi")), row("tidy"),
        row("screen", reason = "slash_terminal_only"), row("deploy", reason = "slash_terminal_only"),
    )

    private fun kind(action: ComposerSlash) = when (action) {
        is ComposerSlash.Send -> "send"
        is ComposerSlash.Unavailable -> "unavailable"
        else -> action.toString()
    }

    @Test
    fun theTableOfTheWebTest() {
        val table = listOf(
            "/greet" to "send", "/greet bob" to "send", "/hi" to "send", "/tidy" to "send", "/tidy it up" to "send",
            "/screen" to "unavailable", "/screen is broken in my app, why?" to "send",
            // Only the server knows these take words or exist: it refuses and the text comes back.
            "/deploy now" to "send", "/panel" to "send", "/panel x" to "send",
            "/nosuch" to "send", "/nosuch now" to "send",
            "/home/someone/notes.txt" to "send", "/home/screen is a folder" to "send",
        )
        for ((text, expected) in table) {
            assertEquals(text, expected, kind(composerSlash(wire, text)))
            assertEquals("$text with an attachment", ComposerSlash.Send(), composerSlash(wire, text, attachments = true))
            assertEquals("$text with a pick", ComposerSlash.Send(), composerSlash(wire, text, picks = true))
        }
    }

    @Test
    fun namesAreParsedAsTheServerParsesThem() {
        assertEquals(SlashText("a", "b\nc"), parseSlash("/a \n b\nc  "))
        assertEquals("a no-break space ends the name too", SlashText("a", "b"), parseSlash("/a\u00a0b"))
        for (text in listOf(" /a", "/", "//a", "a /b", "")) assertEquals(text, null, parseSlash(text))
        assertEquals("a path parses too: it is a message because no list names it", SlashText("home/x", ""), parseSlash("/home/x"))
        assertEquals("an alias names its command", ComposerSlash.Send("greet"), composerSlash(wire, "/hi"))
    }

    private val codex = listOf(SlashModel("gpt-x", "GPT X"))

    @Test
    fun tethersOwnModelAndCodexCompactLeaveOtherWordsAsAMessage() {
        fun own(text: String, models: List<SlashModel>? = codex, localCompact: Boolean = false, isCodex: Boolean = true) =
            composerSlash(wire, text, localCompact = localCompact, codex = isCodex, codexModels = models)
        assertEquals(ComposerSlash.Model("gpt x", "gpt-x"), own("/model gpt x"))
        assertEquals("send", kind(own("/model is wrong here")))
        assertEquals("send", kind(own("/model gpt-x", models = null)))
        assertEquals(ComposerSlash.Model("opus"), own("/model opus", isCodex = false))
        assertEquals("send", kind(own("/model", isCodex = false)))
        assertEquals(ComposerSlash.Compact, own("/compact", localCompact = true))
        assertEquals("send", kind(own("/compact keep the plan", localCompact = true)))
        assertEquals(ComposerSlash.Blocked("exit"), own("/exit"))
    }

    @Test
    fun everyRebuiltRowKeepsTheReason() {
        val controls = listOf(
            row("panel", reason = "slash_terminal_only"),
            row("only-controls", reason = "slash_terminal_only"),
            SessionCommandOption("model", "the server's", null, null, true),
        )
        // The CLI inventory decides membership; a row that cannot run stays, advertised or not.
        val rows = composerCommandList(listOf(CliCommand("panel", "Panel"), CliCommand("greet")), controls)
        assertEquals(
            listOf("greet" to null, "model" to null, "only-controls" to "slash_terminal_only", "panel" to "slash_terminal_only"),
            rows.map { it.name to it.unavailableReason },
        )
        assertEquals(listOf(true, true, false, false), rows.map { it.supported })
        assertEquals("the server's", rows.first { it.name == "model" }.description)
        assertEquals("slash_terminal_only", composerCommandList(null, controls).first { it.name == "panel" }.unavailableReason)
    }

    @Test
    fun aDroppedQueuedCommandKeepsTheNoticesValues() {
        val state = foldTree(
            freshTree(),
            evNullTurn("provider_notice") {
                put("noticeId", "slash:q1"); put("level", "warning"); put("code", "slash_terminal_only_queued")
                put("message", "/panel was not sent")
                putJsonObject("params") { put("name", "panel"); put("n", 2) }
            },
        )
        val notice = (state["providerNotices"] as JsArr).single() as JsObj
        assertEquals(JsStr("panel"), (notice["params"] as JsObj)["name"])
        assertEquals(2.0, ((notice["params"] as JsObj)["n"] as JsNum).value, 0.0)
    }
}
