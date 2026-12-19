package com.tether.app.ui.files

import com.tether.app.ui.files.SyntaxHighlighter.Flavour
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTokens
import com.tether.app.ui.theme.syntax
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** L7b D3-25 / D3-29: the syntax roles of the web's two highlighters, and the code view's line model. */
class SyntaxHighlighterTest {
    private val sample = "export function main() {\n  console.log('hello, world');\n  return 1;\n}\n"

    private fun roles(text: String, name: String, flavour: Flavour = Flavour.Viewer) =
        SyntaxHighlighter.highlight(text, name, flavour).map { text.substring(it.start, it.end) to it.role }

    @Test fun viewerColoursTheReferenceSample() {
        val r = roles(sample, "main.ts")
        assertTrue(r.contains("export" to SyntaxRole.Keyword))
        assertTrue(r.contains("function" to SyntaxRole.Keyword))
        assertTrue(r.contains("return" to SyntaxRole.Keyword))
        assertTrue(r.contains("console" to SyntaxRole.Type))
        assertTrue(r.contains("'hello, world'" to SyntaxRole.Str))
        assertTrue(r.contains("1" to SyntaxRole.Number))
        assertTrue(r.contains(";" to SyntaxRole.Punct) && r.contains("{" to SyntaxRole.Punct) && r.contains("(" to SyntaxRole.Punct))
        assertTrue(r.none { it.first == "main" || it.first == "log" })
    }

    @Test fun editorLeavesConsolePlainAndColoursThePropertyAfterADot() {
        val r = roles(sample, "main.ts", Flavour.Editor)
        assertTrue(r.none { it.first == "console" })
        assertTrue(r.contains("log" to SyntaxRole.Keyword))
    }

    @Test fun htmlPythonAndYamlArePlainInTheViewerAndColouredInTheEditor() {
        assertTrue(roles("<p class=\"a\">x</p>", "a.html").isEmpty())
        assertTrue(roles("def f():\n  return 1\n", "a.py").isEmpty())
        assertTrue(roles("a: 1\n", "a.yaml").isEmpty())
        assertTrue(roles("<p class=\"a\">x</p>", "a.html", Flavour.Editor).contains("<p" to SyntaxRole.Type))
        assertTrue(roles("def f():\n  return 1\n", "a.py", Flavour.Editor).contains("return" to SyntaxRole.Keyword))
        assertTrue(roles("a: 1\n", "a.yaml", Flavour.Editor).contains("a" to SyntaxRole.Keyword))
    }

    @Test fun oneSamplePerViewerLanguage() {
        assertTrue(roles("{\"k\": 1, \"b\": true}", "a.json").containsAll(listOf("\"k\"" to SyntaxRole.Keyword, "1" to SyntaxRole.Number)))
        assertTrue(roles("a { color: #fff; }", "a.css").contains("color" to SyntaxRole.Keyword))
        assertTrue(roles("# Title\n", "a.md").any { it.second == SyntaxRole.Keyword })
        assertTrue(roles("if [ -f x ]; then echo \$HOME; fi", "a.sh").containsAll(listOf("if" to SyntaxRole.Keyword, "\$HOME" to SyntaxRole.Type)))
    }

    @Test fun aBlockCommentAndATemplateStringSpanLines() {
        val text = "/* a\nb */ const s = `x\ny`;"
        val r = roles(text, "a.js")
        assertTrue(r.contains("/* a\nb */" to SyntaxRole.Comment))
        assertTrue(r.contains("`x\ny`" to SyntaxRole.Str))
    }

    @Test fun overTheLimitTheTextIsPlain() {
        assertTrue(SyntaxHighlighter.highlight("a".repeat(SyntaxHighlighter.LIMIT_VIEWER + 1), "a.ts", Flavour.Viewer).isEmpty())
        assertTrue(SyntaxHighlighter.highlight("const a = 1;\n".repeat(100), "a.ts", Flavour.Viewer).isNotEmpty())
    }

    @Test fun gutterNumbersCountLinesAndATrailingNewlineAddsNone() {
        assertEquals(listOf(1, 2, 3, 4), lineNumbers(codeLines(sample, emptyList())).toList())
        assertEquals(listOf(1), lineNumbers(codeLines("", emptyList())).toList())
        assertEquals(listOf(1, 2), lineNumbers(codeLines("a\nb", emptyList())).toList())
    }

    @Test fun aSafeTextTokenWinsOverASyntaxColour() {
        val t = TetherTokens(TetherSkin.Studio)
        val text = "const a = 1; ‮"
        val line = codeLines(text, SyntaxHighlighter.highlight(text, "a.ts", Flavour.Viewer)).single()
        val styled = styledCodeLine(line, last = true, t = t)
        val warn = styled.spanStyles.filter { it.item.color == t.warning }
        assertTrue(warn.isNotEmpty())
        val kw = styled.spanStyles.first { it.item.color == t.syntax.keyword }
        assertTrue(kw.end <= warn.first().start)
        assertTrue(styled.spanStyles.last().item.color == t.warning)
    }

    @Test fun syntaxPaletteMatchesTheWebStylesheet() {
        assertEquals(Color(0xFF0369A1), TetherTokens(TetherSkin.Studio).syntax.keyword)
        assertEquals(Color(0xFF38BDF8), TetherTokens(TetherSkin.StudioDark).syntax.keyword)
    }

    @Test fun aMegabyteMinifiedStringOrAnUnclosedBacktickDoesNotThrow() {
        val big = "a".repeat(1 shl 20)
        for (src in listOf("const s = \"$big", "const s = `$big", "const s = '$big", "{\"$big")) {
            val name = if (src.startsWith("{")) "a.json" else "a.ts"
            SyntaxHighlighter.highlight(src, name, Flavour.Editor)
            SyntaxHighlighter.highlight(src, SyntaxHighlighter.languageFor(name, Flavour.Editor)!!, Flavour.Editor)
        }
    }

    @Test fun aMegabytePythonFileHighlightsUnderATimeBound() {
        val src = buildString { while (length < (1 shl 20)) append("def name_one(x): return x + 1\n").append("abc def_ ghi ".repeat(50)).append("\n") }
        val start = java.lang.management.ManagementFactory.getThreadMXBean().currentThreadCpuTime
        val spans = SyntaxHighlighter.highlight(src, SyntaxHighlighter.Lang.Python, Flavour.Editor)
        val ms = (java.lang.management.ManagementFactory.getThreadMXBean().currentThreadCpuTime - start) / 1_000_000
        assertTrue("took $ms ms of CPU", ms < 5_000)
        assertTrue(spans.isNotEmpty())
    }

    @Test fun aDefNameIsStillATypeAndAnImpostorIsNot() {
        val def = SyntaxHighlighter.highlight("def  foo(): pass", SyntaxHighlighter.Lang.Python, Flavour.Editor)
        assertTrue(def.any { it.start == 5 && it.role == SyntaxRole.Type })
        val not = SyntaxHighlighter.highlight("undef foo", SyntaxHighlighter.Lang.Python, Flavour.Editor)
        assertTrue(not.none { it.start == 6 && it.role == SyntaxRole.Type })
    }

    private val langUnits: Map<SyntaxHighlighter.Lang, List<String>> = mapOf(
        SyntaxHighlighter.Lang.Css to listOf("a", "a:", "1", "-", ".5", "a{", "/*"),
        SyntaxHighlighter.Lang.Markdown to listOf("](", "**", "`", "_", "#"),
        SyntaxHighlighter.Lang.Bash to listOf("\${", "$", "'", "a"),
        SyntaxHighlighter.Lang.Html to listOf("<!a", "a=\"", "a", "a:", "a.", "<a", "="),
        SyntaxHighlighter.Lang.TypeScript to listOf("/*", "'", "`", "a", "1"),
        SyntaxHighlighter.Lang.JavaScript to listOf("a", "1"),
        SyntaxHighlighter.Lang.Json to listOf("\"", "a", "1", "\"a\" "),
        SyntaxHighlighter.Lang.Yaml to listOf("a:", "-", "a", "1"),
        SyntaxHighlighter.Lang.Python to listOf("\'\'\'", "a", "1", "'"),
    )

    private fun fill(unit: String, n: Int) = unit.repeat(n / unit.length + 1).take(n)

    /**
     * A pass with no deadline of its own (a minute), so the bounds measure the rules, not the fallback: wall clock (generous, far
     * below an ANR) and the work done (regex character reads per character of text, deterministic: a quadratic rule is far over).
     */
    private fun timed(label: String, lang: SyntaxHighlighter.Lang, src: String, maxReadsPerChar: Long = LINEAR_READS_PER_CHAR): List<SyntaxSpan> {
        val work = LongArray(1)
        // This thread's CPU time (ta-v4aj): host load stretches the wall clock, not the work; the reads bound below is the real guard.
        val start = java.lang.management.ManagementFactory.getThreadMXBean().currentThreadCpuTime
        val spans = SyntaxHighlighter.highlight(src, lang, Flavour.Editor, deadlineMs = 60_000, work = work)
        val ms = (java.lang.management.ManagementFactory.getThreadMXBean().currentThreadCpuTime - start) / 1_000_000
        assertTrue("$lang $label took $ms ms of CPU", ms < BOUND_MS)
        assertTrue("$lang $label read ${work[0]} chars of ${src.length}", work[0] <= maxReadsPerChar * src.length + 10_000)
        return spans
    }

    @Test fun thirtyTwoLinesOfNineteenNinetyNineCharsAreFastInEveryLanguage() {
        for ((lang, units) in langUnits) for (u in units) {
            val line = fill(u, 1999)
            timed("32x1999 '$u'", lang, (1..32).joinToString("\n") { line }, if (lang == SyntaxHighlighter.Lang.Css) CSS_PER_LINE_READS_PER_CHAR else PER_LINE_READS_PER_CHAR)
        }
    }

    @Test fun aWordThenSixtyThreeThousandNewlinesIsFastInEveryLanguage() {
        for ((lang, units) in langUnits) for (u in units) {
            timed("word+63K newlines '$u'", lang, fill(u, 2000) + "\n".repeat(63_000))
            timed("63K newlines+word '$u'", lang, "\n".repeat(63_000) + fill(u, 1999))
        }
    }

    @Test fun anAdversarialSixtyFourKiBLineIsPlainAndFastInEveryLanguage() {
        for ((lang, units) in langUnits) for (u in units) {
            val spans = timed("64KiB line '$u'", lang, fill(u, 64 * 1024))
            assertTrue("$lang 64KiB line stays plain", spans.isEmpty())
        }
    }

    @Test fun aShortLineThenASixtyFourKiBLineThenAShortLineKeepsTheColoursAround() {
        fun rep(unit: String) = unit.repeat(64 * 1024 / unit.length)
        val cases = mapOf(
            SyntaxHighlighter.Lang.TypeScript to Triple("const a = 1;", rep("1 "), "let b = 2;"),
            SyntaxHighlighter.Lang.Css to Triple("@media x {", rep("1px "), "a { color: red }"),
            SyntaxHighlighter.Lang.Markdown to Triple("# Title", rep("`a` "), "# Other"),
            SyntaxHighlighter.Lang.Json to Triple("{\"a\": 1,", rep("1, "), "\"b\": true}"),
            SyntaxHighlighter.Lang.Python to Triple("def f(): pass", rep("1 "), "return None"),
        )
        for ((lang, c) in cases) {
            val src = c.first + "\n" + c.second + "\n" + c.third
            val spans = timed("short/64KiB/short", lang, src)
            val l2 = c.first.length + 1
            val l3 = l2 + c.second.length + 1
            assertTrue("$lang colours line 1", spans.any { it.end <= l2 })
            assertTrue("$lang leaves the long line plain", spans.none { it.start < l3 - 1 && it.end > l2 })
            assertTrue("$lang colours line 3", spans.any { it.start >= l3 })
        }
    }

    @Test fun everyShortLineAroundManyLongOnesStaysColoured() {
        val src = (1..20).joinToString("\n") { if (it % 2 == 0) "y".repeat(2500) else "const v$it = $it;" }
        val spans = SyntaxHighlighter.highlight(src, SyntaxHighlighter.Lang.TypeScript, Flavour.Editor)
        assertEquals(10, spans.count { src.substring(it.start, it.end) == "const" })
    }

    @Test fun aPassPastItsDeadlineOrCancelledFallsBackToPlain() {
        val big = "const a = 1;\n".repeat(60_000)
        assertTrue(SyntaxHighlighter.highlight(big, SyntaxHighlighter.Lang.TypeScript, Flavour.Editor, deadlineMs = 0).isEmpty())
        assertTrue(SyntaxHighlighter.highlight(big, SyntaxHighlighter.Lang.TypeScript, Flavour.Editor, cancelled = { true }).isEmpty())
        assertTrue(SyntaxHighlighter.highlight(big, SyntaxHighlighter.Lang.TypeScript, Flavour.Editor).isNotEmpty())
    }

    @Test fun aNewerPassCancelsTheRunningOneInsideTheRegex() {
        val big = "const a = 1;\n".repeat(60_000)
        var calls = 0
        val spans = SyntaxHighlighter.highlight(big, SyntaxHighlighter.Lang.TypeScript, Flavour.Editor, cancelled = { ++calls > 3 })
        assertTrue(spans.isEmpty())
        assertTrue("the cancel flag was polled while lexing", calls > 3)
    }

    /** R6: the slice boundary is the check point (a device's native regex never reads through Watched), so these run with the in-regex reads off. */
    private fun withoutInRegexChecks(block: () -> Unit) {
        SyntaxHighlighter.inRegexChecks = false
        try { block() } finally { SyntaxHighlighter.inRegexChecks = true }
    }

    @Test fun aPassPastItsDeadlineStopsAtTheNextSliceWithoutAnyRegexRead() = withoutInRegexChecks {
        val big = "const a = 1;\n".repeat(20_000) // 260 KB: about 16 slices
        var clock = 0L
        var reads = 0
        val spans = SyntaxHighlighter.highlight(big, SyntaxHighlighter.Lang.TypeScript, Flavour.Editor, deadlineMs = 3_000, nanoTime = { reads++; clock += 1_000_000_000L; clock })
        assertTrue("plain once past the deadline", spans.isEmpty())
        assertTrue("stopped within a few slices, not after the whole text ($reads clock reads)", reads in 1..6)
    }

    @Test fun aCancelledPassStopsAtTheNextSliceWithoutAnyRegexRead() = withoutInRegexChecks {
        val big = "const a = 1;\n".repeat(20_000)
        var polls = 0
        val spans = SyntaxHighlighter.highlight(big, SyntaxHighlighter.Lang.TypeScript, Flavour.Editor, cancelled = { ++polls > 2 })
        assertTrue(spans.isEmpty())
        assertEquals(3, polls)
    }

    @Test fun aBlockCommentAcrossManySlicesStaysOneComment() = withoutInRegexChecks {
        val body = "x ".repeat(40).trimEnd() + "\n"
        val text = "const a = 1;\n/*\n" + body.repeat(1_500) + "*/\nconst b = 2;\n" // about 120 KB inside the comment
        val spans = SyntaxHighlighter.highlight(text, SyntaxHighlighter.Lang.TypeScript, Flavour.Editor)
        val comments = spans.filter { it.role == SyntaxRole.Comment }
        assertEquals(1, comments.size)
        assertEquals(text.indexOf("/*"), comments[0].start)
        assertEquals(text.indexOf("*/") + 2, comments[0].end)
        assertTrue(spans.any { text.substring(it.start, it.end) == "b" || text.substring(it.start, it.end) == "const" && it.start > comments[0].end })
    }

    /** R6b: a comment crossing every slice end must not grow the ordinary-code region; every region stays within one slice and the deadline is checked per slice. */
    @Test fun aCommentAtEachSliceEndNeverWidensOrdinaryRegions() = withoutInRegexChecks {
        val code = "const a = 1;\n"
        val comment = "/* aaaaaaaaaaaaaaaaaaaa\nb */"
        val sb = StringBuilder()
        var sliceStart = 0
        // ordinary code up to just before a slice end, then a short multi-line comment whose first line ends past it (so it straddles
        // that slice end); the next slice starts where the comment ends. Repeated to ~1 MB.
        while (sb.length < 1_000_000) {
            while (sb.length - sliceStart < SyntaxHighlighter.SLICE - 12) sb.append(code)
            sb.append(comment)
            sliceStart = sb.length
        }
        val text = sb.toString()
        SyntaxHighlighter.maxRegionSeen = 0
        var checks = 0
        val spans = SyntaxHighlighter.highlight(text, SyntaxHighlighter.Lang.TypeScript, Flavour.Editor, cancelled = { checks++; false })
        assertTrue("every ordinary region within one slice plus a line (${SyntaxHighlighter.maxRegionSeen})", SyntaxHighlighter.maxRegionSeen <= SyntaxHighlighter.SLICE + 64)
        assertTrue("the cancel flag was checked about once per slice ($checks)", checks >= text.length / (SyntaxHighlighter.SLICE + 64))
        assertEquals("every comment stays one coloured comment (comments ${spans.count { it.role == SyntaxRole.Comment }}, spans ${spans.size})", text.split("/* a").size - 1, spans.count { it.role == SyntaxRole.Comment && text.startsWith("/* a", it.start) && text.startsWith("b */", it.end - 4) })
    }

    @Test fun malformedUtf8IsReplacedAndHighlightedWithoutACrash() {
        val bytes = "const a = 1;\n".toByteArray() + byteArrayOf(0xC3.toByte(), 0x28, 0xFF.toByte(), 0xFE.toByte()) + "\nlet b = 2;".toByteArray()
        val text = String(bytes, Charsets.UTF_8)
        assertTrue(text.contains('�'))
        val spans = SyntaxHighlighter.highlight(text, SyntaxHighlighter.Lang.TypeScript, Flavour.Editor)
        assertTrue(spans.any { text.substring(it.start, it.end) == "const" })
    }

    private companion object {
        const val BOUND_MS = 2_000L
        /** Reads per char where no rule may rescan a line (observed worst: about 15). */
        const val LINEAR_READS_PER_CHAR = 100L
        /** 32 lines of 1999 chars: CSS may rescan its own line for a selector after a colon (about 510), never more. */
        const val CSS_PER_LINE_READS_PER_CHAR = 700L
        /** The other languages rescan nothing worth 200 per char (observed worst: about 20). */
        const val PER_LINE_READS_PER_CHAR = 200L
    }
}
