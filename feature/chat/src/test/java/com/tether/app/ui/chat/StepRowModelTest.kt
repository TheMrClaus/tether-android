package com.tether.app.ui.chat

import com.tether.app.protocol.model.TurnBlock
import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.JsObj
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACTROW-a D1-D4 / M1: the pure row model is the port of the web's tests/step-row-model.test.mjs (every case keeps its web
 * name in its test name): the kind table, the meta rules, the argument rules A1-A5, thinking and the states.
 */
class StepRowModelTest {
    private val ctx = StepRowContext(cwd = "/w/p", richCodex = true)

    private fun block(name: String, input: String = "{}", extra: String = """"done":true"""): JsObj =
        JsCodec.parse("""{"blockId":"b","kind":"tool","name":"$name","input":$input,$extra}""") as JsObj

    private fun view(name: String, input: String = "{}", extra: String = """"done":true""", c: StepRowContext = ctx) =
        stepRowView(block(name, input, extra), c)

    private fun arg(v: StepRowView) = v.head + v.tail

    private class Case(val name: String, val input: String, val kind: StepKind, val glyph: StepGlyph, val done: String, val running: String, val arg: String)

    private val cases = listOf(
        Case("Bash", """{"command": "npm test" }""", StepKind.Shell, StepGlyph.Terminal, "Ran", "Running", "npm test"),
        Case("command_execution", """{"command": "ls" }""", StepKind.Shell, StepGlyph.Terminal, "Ran", "Running", "ls"),
        Case("shell", """{"command": "ls" }""", StepKind.Shell, StepGlyph.Terminal, "Ran", "Running", "ls"),
        Case("bash", """{"command": "ls" }""", StepKind.Shell, StepGlyph.Terminal, "Ran", "Running", "ls"),
        Case("Read", """{"file_path": "/w/p/a.ts" }""", StepKind.Read, StepGlyph.FileText, "Read", "Reading", "a.ts"),
        Case("read", """{"filePath": "/w/p/src/a.ts" }""", StepKind.Read, StepGlyph.FileText, "Read", "Reading", "src/a.ts"),
        Case("NotebookRead", """{"notebook_path": "/w/p/n.ipynb" }""", StepKind.Read, StepGlyph.FileText, "Read", "Reading", "n.ipynb"),
        Case("read", """{"path": "/w/p/z" }""", StepKind.Read, StepGlyph.FileText, "Read", "Reading", "z"),
        Case("image_view", """{"path": "/w/p/i.png" }""", StepKind.Read, StepGlyph.Image, "Viewed", "Viewing", "i.png"),
        Case("Edit", """{"file_path": "/w/p/a.ts" }""", StepKind.Edit, StepGlyph.FilePen, "Edited", "Editing", "a.ts"),
        Case("MultiEdit", """{"file_path": "/w/p/a.ts" }""", StepKind.Edit, StepGlyph.FilePen, "Edited", "Editing", "a.ts"),
        Case("NotebookEdit", """{"notebook_path": "/w/p/a.ipynb" }""", StepKind.Edit, StepGlyph.FilePen, "Edited", "Editing", "a.ipynb"),
        Case("edit", """{"filePath": "/w/p/a.ts" }""", StepKind.Edit, StepGlyph.FilePen, "Edited", "Editing", "a.ts"),
        Case("patch", """{"filePath": "/w/p/a.ts" }""", StepKind.Edit, StepGlyph.FilePen, "Edited", "Editing", "a.ts"),
        Case("apply_patch", """{"path": "/w/p/a.ts" }""", StepKind.Edit, StepGlyph.FilePen, "Edited", "Editing", "a.ts"),
        Case("Write", """{"file_path": "/w/p/a.ts","content": "x" }""", StepKind.Write, StepGlyph.FilePlus, "Wrote", "Writing", "a.ts"),
        Case("write", """{"filePath": "/w/p/a.ts","content": "x" }""", StepKind.Write, StepGlyph.FilePlus, "Wrote", "Writing", "a.ts"),
        Case("Grep", """{"pattern": "foo.*bar" }""", StepKind.Search, StepGlyph.TextSearch, "Searched", "Searching", "foo.*bar"),
        Case("grep", """{"pattern": "x" }""", StepKind.Search, StepGlyph.TextSearch, "Searched", "Searching", "x"),
        Case("Glob", """{"pattern": "**/*.ts" }""", StepKind.List, StepGlyph.FolderSearch, "Listed", "Listing", "**/*.ts"),
        Case("LS", """{"path": "/w/p/lib" }""", StepKind.List, StepGlyph.FolderSearch, "Listed", "Listing", "lib"),
        Case("ls", """{"path": "x" }""", StepKind.List, StepGlyph.FolderSearch, "Listed", "Listing", "x"),
        Case("glob", """{"pattern": "*" }""", StepKind.List, StepGlyph.FolderSearch, "Listed", "Listing", "*"),
        Case("list", """{"path": "x" }""", StepKind.List, StepGlyph.FolderSearch, "Listed", "Listing", "x"),
        Case("find", """{"pattern": "*.c" }""", StepKind.List, StepGlyph.FolderSearch, "Listed", "Listing", "*.c"),
        Case("WebFetch", """{"url": "https://www.example.com/a?b=1" }""", StepKind.Fetch, StepGlyph.Globe, "Fetched", "Fetching", "example.com/a?b=1"),
        Case("webfetch", """{"url": "http://x.io" }""", StepKind.Fetch, StepGlyph.Globe, "Fetched", "Fetching", "x.io"),
        Case("WebSearch", """{"query": "tether docs" }""", StepKind.WebSearch, StepGlyph.Globe, "Searched web", "Searching web", "tether docs"),
        Case("websearch", """{"query": "q" }""", StepKind.WebSearch, StepGlyph.Globe, "Searched web", "Searching web", "q"),
        Case("web_search", """{"query": "q" }""", StepKind.WebSearch, StepGlyph.Globe, "Searched web", "Searching web", "q"),
        Case("mcp__github__create_issue", """{}""", StepKind.Mcp, StepGlyph.Plug, "Called", "Calling", "github · create_issue"),
        Case("mcp__a__b__c", """{}""", StepKind.Mcp, StepGlyph.Plug, "Called", "Calling", "a · b__c"),
        Case("mcp:srv/tl", """{}""", StepKind.Mcp, StepGlyph.Plug, "Called", "Calling", "srv · tl"),
        Case("TodoWrite", """{"todos": [{"status": "completed" }, {"status": "pending" }, {"status": "completed" }] }""", StepKind.Todos, StepGlyph.ListChecks, "Updated todos", "Updating todos", "2 of 3 done"),
        Case("todowrite", """{"todos": [] }""", StepKind.Todos, StepGlyph.ListChecks, "Updated todos", "Updating todos", "0 of 0 done"),
        Case("image_generation", """{"savedPath": "/w/p/out/cat.png" }""", StepKind.ImageGen, StepGlyph.Image, "Generated image", "Generating image", "cat.png"),
        Case("Skill", """{"skill": "pdf","note": "n" }""", StepKind.Generic, StepGlyph.Wrench, "Used", "Using", "Skill · pdf"),
        Case("ExitPlanMode", """{}""", StepKind.Generic, StepGlyph.Wrench, "Used", "Using", "ExitPlanMode"),
        Case("Agent", """{"description": "Find it" }""", StepKind.Subagent, StepGlyph.Bot, "Delegated", "Delegating", "Find it"),
        Case("Task", """{"prompt": "Do thing\nmore" }""", StepKind.Subagent, StepGlyph.Bot, "Delegated", "Delegating", "Do thing …"),
    )

    @Test fun kindsSpec2_3_verbDoneRunningIconArgument() {
        for (c in cases) {
            val d = view(c.name, c.input)
            assertEquals("${c.name} kind", c.kind, d.kind)
            assertEquals("${c.name} glyph", c.glyph, d.glyph)
            assertEquals("${c.name} verb", c.done, d.verb)
            assertEquals("${c.name} arg", c.arg, arg(d))
            val r = view(c.name, c.input, """"done":false""")
            assertEquals("${c.name} running verb", c.running, r.verb)
            assertEquals(ToolState.Running, r.state)
        }
    }

    @Test fun openCodeTaskSubagentIsASubagentOnlyOnAnOpencodeServeV2SessionElsewhereGeneric() {
        val oc = ctx.copy(richOpencode = true)
        val task = view("task", """{"description":"D","subagent_type":"general"}""", c = oc)
        assertEquals(StepKind.Subagent, task.kind)
        assertEquals("general", task.meta)
        assertEquals("build", view("subagent", """{"description":"D","subagent_type":"build"}""", c = oc).meta)
        assertEquals(StepKind.Generic, view("task", """{"description":"D"}""").kind)
    }

    @Test fun claudeSubagentMetaCountsStepsWithSubagentThreadsFilter() {
        val thread = """"subagent":{"order":["a","b","c"],"entries":{"a":{"key":"a","kind":"message","text":"x"},"b":{"key":"b","kind":"thinking","text":"hm"},"c":{"key":"c","kind":"tool","name":"Bash"}}}"""
        val extra = """"done":true,$thread"""
        assertEquals("3 steps", view("Task", """{"description":"d"}""", extra, ctx.copy(showThinking = true)).meta)
        assertEquals("2 steps", view("Task", """{"description":"d"}""", extra, ctx.copy(showThinking = false)).meta)
        val one = """"done":true,"subagent":{"order":["c"],"entries":{"c":{"key":"c","kind":"tool","name":"Bash"}}}"""
        assertEquals("1 step", view("Task", """{"description":"d"}""", one).meta)
    }

    @Test fun codexCollaborationVerbByActionPromptOrNAgentsModelMetaSubagentActivity() {
        fun v(name: String, input: String = "{}", running: Boolean = false) = view(name, input, """"done":${!running}""")
        val sp = v("collaboration:spawnAgent", """{"prompt":"go now","model":"gpt-x"}""")
        assertEquals(listOf("Started agent", "go now", "gpt-x"), listOf(sp.verb, arg(sp), sp.meta))
        assertEquals(StepKind.Subagent, sp.kind)
        assertEquals("Starting agent", v("collaboration:spawnAgent", running = true).verb)
        assertEquals("Messaged agent", v("collaboration:sendInput").verb)
        assertEquals("Waited for agents", v("collaboration:wait", """{"receiverThreadIds":["a","b"]}""").verb)
        assertEquals("2 agents", arg(v("collaboration:wait", """{"receiverThreadIds":["a","b"]}""")))
        assertEquals("Closed agent", v("collaboration:closeAgent").verb)
        assertEquals("Resuming agent", v("collaboration:resumeAgent", running = true).verb)
        assertEquals("Coordinated other", v("collaboration:other").verb)
        assertEquals("Coordinating other", v("collaboration:other", running = true).verb)
        val sa = v("subagent_activity", """{"kind":"started"}""", running = true)
        assertEquals(listOf(StepKind.Subagent, "Subagent", "started"), listOf(sa.kind, sa.verb, arg(sa)))
    }

    @Test fun codexRichViewsFeedShellCommandAndFileChange() {
        assertEquals("git status", arg(view("command_execution", """{"command":"git status"}""")))
        val fc = view(
            "file_change",
            """{"changes":[{"path":"/w/p/a.ts","kind":"update","diff":"--- a/a.ts\n+++ b/a.ts\n@@ -1 +1,2 @@\n-x\n+y\n+z\n"},{"path":"/w/p/b.ts","kind":"add","diff":"+++ b/b.ts\n+q\n"}]}""",
        )
        assertEquals(listOf(StepKind.Edit, StepGlyph.FilePen, "Changed", "a.ts", "+3 \u22121 \u00b7 2 files"), listOf(fc.kind, fc.glyph, fc.verb, arg(fc), fc.meta))
        assertEquals("Changing", view("file_change", """{"changes":[]}""", """"done":false""").verb)
    }

    @Test fun theCodexOnlyNamesAreGenericWithoutRichCodex() {
        val off = ctx.copy(richCodex = false)
        assertEquals(StepKind.Generic, view("file_change", """{"changes":[]}""", c = off).kind)
        assertEquals(StepKind.Generic, view("mcp:srv/tl", c = off).kind)
        assertEquals(StepKind.Generic, view("collaboration:wait", c = off).kind)
        assertEquals(StepKind.Generic, view("subagent_activity", c = off).kind)
        // The Claude tools the old table named are generic too (the web table has no case for them).
        for (n in listOf("BashOutput", "KillShell", "TaskCreate")) assertEquals(n, StepKind.Generic, view(n).kind)
    }

    @Test fun waitPollOfARunningCommandIsAShellRow() {
        val v = view("wait", """{"command":"npm run dev","target":"p1"}""")
        assertEquals(listOf(StepKind.Shell, "Waited on", "npm run dev"), listOf(v.kind, v.verb, arg(v)))
        assertEquals("Waiting on", view("wait", """{"command":"x","target":"p1"}""", """"done":false""").verb)
    }

    @Test fun antigravityRowsAreGatedOnTheNameAndItsOwnArgKey() {
        val rc = view("run_command", """{"CommandLine":"git log"}""")
        assertEquals(listOf(StepKind.Shell, "Ran", "git log"), listOf(rc.kind, rc.verb, arg(rc)))
        assertEquals(StepKind.Generic, view("run_command", """{"command":"x"}""").kind)
        assertEquals("a.kt", arg(view("read_file", """{"Path":"/w/p/a.kt"}""")))
        assertEquals("+1", view("write_file", """{"Path":"/w/p/w.kt","Content":"x"}""").meta)
        val sub = view("invoke_subagent", """{"Prompt":"Review it","Role":"reviewer"}""")
        assertEquals(listOf("Delegated", "Review it", "reviewer"), listOf(sub.verb, arg(sub), sub.meta))
        assertEquals(StepKind.Generic, view("invoke_subagent", """{"prompt":"x"}""").kind)
        val tether = view("mcp_tether_spawn", """{}""")
        assertEquals(listOf(StepKind.Mcp, "tether \u00b7 spawn"), listOf(tether.kind, arg(tether)))
    }

    @Test fun k2LineRange() {
        assertEquals("L1480\u20131599", view("Read", """{"file_path":"/w/p/a","offset":1480,"limit":120}""").meta)
        assertEquals("from L5", view("Read", """{"file_path":"/w/p/a","offset":5}""").meta)
        assertEquals("", view("Read", """{"file_path":"/w/p/a"}""").meta)
    }

    @Test fun k3DiffstatForEveryEditShape() {
        assertEquals("+2 \u22121", view("Edit", """{"file_path":"a","old_string":"a\nb","new_string":"a\nc\nd"}""").meta)
        assertEquals("+1 \u22121", view("edit", """{"filePath":"a","oldString":"x","newString":"y"}""").meta)
        assertEquals("+2 \u22121", view("Edit", """{"file_path":"a","edits":[{"oldText":"x","newText":"y\nz"}]}""").meta)
        assertEquals("+2 \u22122", view("MultiEdit", """{"file_path":"a","edits":[{"old_string":"1","new_string":"2"},{"old_string":"3","new_string":"4"}]}""").meta)
        assertEquals("not computable -> omitted", "", view("Edit", """{"file_path":"a"}""").meta)
    }

    @Test fun k4WriteLineCountK5K6In() {
        assertEquals("+3", view("Write", """{"file_path":"a","content":"a\nb\nc\n"}""").meta)
        assertEquals("+0", view("Write", """{"file_path":"a","content":""}""").meta)
        assertEquals("in lib", view("Grep", """{"pattern":"p","path":"/w/p/lib"}""").meta)
        assertEquals("in *.ts", view("Grep", """{"pattern":"p","glob":"*.ts"}""").meta)
        assertEquals("in lib", view("Glob", """{"pattern":"*.ts","path":"/w/p/lib"}""").meta)
        assertEquals("", view("Glob", """{"pattern":"*.ts"}""").meta)
    }

    @Test fun a1FirstNonEmptyLinePlusEllipsisA2WhitespaceCollapses() {
        assertEquals("echo a b \u2026", arg(view("Bash", """{"command":"\n  echo   a\tb \nsecond"}""")).replace(" …", " \u2026"))
        assertEquals("echo a b", arg(view("Bash", """{"command":"echo   a    b"}""")))
    }

    @Test fun a3DomTextCappedAt240TitleKeepsTheFullValueCap1000() {
        val v = view("Bash", """{"command":"${"x".repeat(1500)}"}""")
        assertEquals(240, v.head.length)
        assertEquals(1000, v.title.length)
    }

    @Test fun a4CwdRelativePathSplitsHeadDirTailBasenameOutsideCwdStaysAbsolute() {
        val v = view("Read", """{"file_path":"/w/p/lib/deep/x.ts"}""")
        assertEquals(listOf("lib/deep/", "x.ts"), listOf(v.head, v.tail))
        val out = view("Read", """{"file_path":"/etc/hosts"}""")
        assertEquals(listOf("/etc/", "hosts"), listOf(out.head, out.tail))
        val bare = view("Read", """{"file_path":"/w/p/x.ts"}""")
        assertEquals(listOf("", "x.ts"), listOf(bare.head, bare.tail))
        assertEquals("a sibling prefix is not inside cwd", "/w/pp/", view("Read", """{"file_path":"/w/pp/x.ts"}""").head)
        assertEquals("", view("Bash", """{"command":"ls"}""").tail)
        assertFalse(view("Bash", """{"command":"ls"}""").prose)
    }

    @Test fun m2CwdOfTheContextDecidesTheRelativePath() {
        val inside = view("Read", """{"file_path":"/w/p/src/a.ts"}""", c = ctx.copy(cwd = "/w/p"))
        assertEquals(listOf("src/", "a.ts"), listOf(inside.head, inside.tail))
        val sibling = view("Read", """{"file_path":"/w/p/src/a.ts"}""", c = ctx.copy(cwd = "/w/pp"))
        assertEquals("/w/p/src/", sibling.head)
        assertEquals("/w/p/src/", view("Read", """{"file_path":"/w/p/src/a.ts"}""", c = ctx.copy(cwd = null)).head)
    }

    @Test fun a5NoArgumentEmptyArgVerbAloneA7ProseFlag() {
        val v = view("Read", "{}")
        assertEquals(listOf("", "", ""), listOf(v.head, v.tail, v.title))
        assertTrue(view("Task", """{"description":"d"}""").prose)
    }

    private fun th(text: String, c: StepRowContext = ctx, done: Boolean = true) = thinkingStepView(TurnBlock("t", "thinking", text = text, done = done), c)

    @Test fun k14ThinkingMarkdownMarkersStrippedFirstNonEmptyLineProse() {
        val v = th("\n## **Plan** the `work`\nmore")
        assertEquals(listOf(StepKind.Thinking, StepGlyph.Brain, "Thought", "Plan the work \u2026", true), listOf(v.kind, v.glyph, v.verb, v.head.replace(" …", " \u2026"), v.prose))
        assertEquals("item x", th("- item _x_").head)
        assertEquals("quote", th("> quote").head)
    }

    @Test fun k14ThinkingRunningOnlyWhileNotDoneAndTheTurnIsOpen() {
        assertEquals(ToolState.Running, th("x", ctx.copy(turnOpen = true), done = false).state)
        assertEquals("Thinking", th("x", ctx.copy(turnOpen = true), done = false).verb)
        assertEquals(ToolState.Done, th("x", ctx.copy(turnOpen = false), done = false).state)
        assertEquals("Thought", th("x", ctx.copy(turnOpen = false), done = false).verb)
    }

    @Test fun statesRunningDoneNotTrueWordPlusElapsed() {
        val v = view("Bash", """{"command":"x"}""", """"done":false,"elapsedSeconds":14""")
        assertEquals(listOf(ToolState.Running, "running", StepStateGlyph.Loader, "14s"), listOf(v.state, v.stateWord, v.stateGlyph, v.elapsed))
        assertEquals("running \u00b7 14s", v.words)
        assertEquals("", view("Bash", """{"command":"x"}""", """"done":false""").elapsed)
    }

    @Test fun statesDone() {
        val v = view("Bash", """{"command":"x"}""", """"done":true,"elapsedSeconds":14""")
        assertEquals(listOf(ToolState.Done, "done", StepStateGlyph.Check, ""), listOf(v.state, v.stateWord, v.stateGlyph, v.elapsed))
    }

    @Test fun statesErrorAndDeniedWhenADenialIsAnchored() {
        val e = view("Bash", """{"command":"x"}""", """"done":true,"isError":true""")
        assertEquals(listOf(ToolState.Error, "error", StepStateGlyph.AlertTriangle), listOf(e.state, e.stateWord, e.stateGlyph))
        val d = view("Bash", """{"command":"x"}""", """"done":true,"isError":true""", ctx.copy(denied = true))
        assertEquals(listOf(ToolState.Error, "denied", StepStateGlyph.Ban), listOf(d.state, d.stateWord, d.stateGlyph))
        // a denial anchored to a block that did not error changes nothing
        assertEquals("done", view("Bash", """{"command":"x"}""", c = ctx.copy(denied = true)).stateWord)
    }

    @Test fun statesInterruptedIsNotAnErrorIssue184EvenWithIsError() {
        val v = view("Bash", """{"command":"x"}""", """"done":true,"isError":true,"interrupted":true""")
        assertEquals(listOf(ToolState.Interrupted, "interrupted", StepStateGlyph.CircleStop), listOf(v.state, v.stateWord, v.stateGlyph))
    }

    @Test fun theAccessibleLabelIsVerbArgMetaCommaWords() {
        assertEquals("Ran git status, done", view("Bash", """{"command":"git status"}""").label)
        assertEquals("Read src/config.ts L10\u201329, done", view("Read", """{"file_path":"/w/p/src/config.ts","offset":10,"limit":20}""").label)
        assertEquals("Running npm test, running \u00b7 12s", view("Bash", """{"command":"npm test"}""", """"done":false,"elapsedSeconds":12""").label)
        assertEquals("Edited src/config.ts +1 \u22121, denied", view("Edit", """{"file_path":"/w/p/src/config.ts","old_string":"a","new_string":"b"}""", """"done":true,"isError":true""", ctx.copy(denied = true)).label)
    }

    @Test fun genericIsNameDotFirstStringInputOrTheNameAlone() {
        assertEquals("Skill \u00b7 pdf", arg(view("Skill", """{"skill":"pdf","note":"n"}""")))
        assertEquals("Frobnicate", arg(view("Frobnicate", """{"alpha":2}""")))
        assertEquals("Used", view("Frobnicate").verb)
    }

    @Test fun stepRowMediaItemsAreTheOutputsThenTheSubagentToolEntriesAnyState() {
        val img = """[{"type":"image","source":{"type":"base64","media_type":"image/png","data":"AAAA"}}]"""
        val own = JsCodec.parse("""{"kind":"tool","name":"Read","done":false,"interrupted":true,"output":$img}""") as JsObj
        assertEquals(1, stepRowMediaItems(own).size)
        val agent = JsCodec.parse(
            """{"kind":"tool","name":"Agent","done":true,"output":"ok","subagent":{"order":["a","b"],"entries":{"a":{"kind":"tool","output":$img},"b":{"kind":"message","output":$img}}}}""",
        ) as JsObj
        assertEquals(1, stepRowMediaItems(agent).size)
        assertEquals(0, stepRowMediaItems(JsCodec.parse("""{"kind":"message","output":$img}""") as JsObj).size)
    }
}
