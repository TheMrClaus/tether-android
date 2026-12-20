package com.tether.app.ui.chat

import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.JsObj
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ACTROW-a D5: the port of the web's `copyActionsFor` cases (tests/step-sheet.test.mjs "S6 copy actions") and one per primary. */
class StepCopyActionsTest {
    private fun block(name: String, input: String = "{}", extra: String = """"done":true"""): JsObj =
        JsCodec.parse("""{"blockId":"b","kind":"tool","name":"$name","input":$input,$extra}""") as JsObj

    private fun actions(raw: JsObj, codex: Boolean = false, opencode: Boolean = false, ctx: StepRowContext = StepRowContext(cwd = "/w/p", richCodex = codex, richOpencode = opencode)) =
        copyActionsFor(raw, stepRowView(raw, ctx), codex, opencode)

    private fun labels(raw: JsObj, codex: Boolean = false, opencode: Boolean = false) = actions(raw, codex, opencode).map { it.label }

    @Test fun theFirstButtonIsPerKindInWords() {
        assertEquals(listOf("Copy command"), labels(block("Bash", """{"command":"npm run typecheck"}""")))
        assertEquals(listOf("Copy path"), labels(block("Read", """{"file_path":"/w/p/a.ts"}""")))
        assertEquals(listOf("Copy pattern"), labels(block("Grep", """{"pattern":"foo"}""")))
        assertEquals(listOf("Copy URL"), labels(block("WebFetch", """{"url":"https://x.dev/a"}""")))
        assertEquals(listOf("Copy query"), labels(block("WebSearch", """{"query":"q"}""")))
        assertEquals(listOf("Copy prompt"), labels(block("Task", """{"description":"d","prompt":"do it"}""")))
        assertEquals(listOf("Copy input"), labels(block("mcp__gh__get_issue", """{"n":1}""")))
        val thinking = JsCodec.parse("""{"blockId":"k","kind":"thinking","text":"hmm","done":true}""") as JsObj
        assertEquals(listOf("Copy text"), copyActionsFor(thinking, thinkingStepView(com.tether.app.protocol.model.TurnBlock("k", "thinking", text = "hmm", done = true)), false, false).map { it.label })
    }

    @Test fun copyOutputOnlyWhenThereIsOutputTextAndItShowsLiveOnceAStreamingToolHasSome() {
        val cmd = """{"command":"npm run typecheck"}"""
        assertEquals(listOf("Copy command"), labels(block("Bash", cmd, "\"done\":true,\"output\":\"\"")))
        assertEquals(listOf("Copy command", "Copy output"), labels(block("Bash", cmd, "\"done\":true,\"output\":\"all good\"")))
        assertEquals(listOf("Copy command"), labels(block("Bash", cmd, """"done":false""")))
        assertEquals(listOf("Copy command", "Copy output"), labels(block("Bash", cmd, "\"done\":false,\"output\":\"partial\"")))
    }

    @Test fun neverCopyOutputForThinking() {
        val raw = JsCodec.parse("""{"blockId":"k","kind":"thinking","text":"hmm","output":"x","done":true}""") as JsObj
        val view = thinkingStepView(com.tether.app.protocol.model.TurnBlock("k", "thinking", text = "hmm", done = true))
        assertEquals(listOf("Copy text"), copyActionsFor(raw, view, false, false).map { it.label })
    }

    @Test fun theCopyTextCarriesTheWholeValueVerbatimNeverTrimmed() {
        val long = "x".repeat(2000)
        val (command, output) = actions(block("Bash", """{"command":"$long"}""", "\"done\":true,\"output\":\"out\""))
        assertEquals(2000, command.text.length)
        assertEquals("out", output.text)
        assertEquals("  a b  ", actions(block("Bash", """{"command":"  a b  "}"""))[0].text)
    }

    @Test fun fieldIsTheFirstNonEmptyStringAndPathFallsBackToTheTitle() {
        assertEquals("/p/a", actions(block("Read", """{"file_path":"","filePath":"/p/a"}"""))[0].text)
        assertEquals("/p/img.png", actions(block("image_generation", """{"savedPath":"/p/img.png"}"""))[0].text)
        assertEquals("src", actions(block("Grep", """{"path":"src"}"""))[0].text)
        assertTrue(actions(block("WebFetch", "{}")).isEmpty())
    }

    @Test fun aCodexCommandAndAFileChangeAndAnMcpCallUseTheirRichViews() {
        val cmd = block("command_execution", """{"command":"git status"}""", """"done":true,"output":{"text":"clean"}""")
        assertEquals(listOf("git status", "clean"), actions(cmd, codex = true).map { it.text })
        val fc = block("file_change", """{"changes":[{"path":"/a","kind":"update","diff":"+x"},{"path":"/b","kind":"add","diff":""},{"path":"/c","kind":"add","diff":"+y"}]}""")
        assertEquals(listOf("Copy diff" to "+x\n+y"), actions(fc, codex = true).map { it.label to it.text })
        val mcp = block("mcp:srv/tl", "{}", """"done":true,"output":{"result":{"content":"r"}}""")
        assertEquals("Copy input", actions(mcp, codex = true).first().label)
    }

    @Test fun anOpencodeSubagentCopiesItsPromptAndItsTaskOutput() {
        val task = block("task", """{"description":"D","prompt":"the prompt"}""", """"done":true,"output":"result text"""")
        val a = actions(task, opencode = true)
        assertEquals(listOf("Copy prompt" to "the prompt"), a.take(1).map { it.label to it.text })
        assertEquals("Copy output", a.last().label)
    }
}
