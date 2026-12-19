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
        val start = System.nanoTime()
        val spans = SyntaxHighlighter.highlight(src, SyntaxHighlighter.Lang.Python, Flavour.Editor)
        val ms = (System.nanoTime() - start) / 1_000_000
        assertTrue("took $ms ms", ms < 5_000)
        assertTrue(spans.isNotEmpty())
    }

    @Test fun aDefNameIsStillATypeAndAnImpostorIsNot() {
        val def = SyntaxHighlighter.highlight("def  foo(): pass", SyntaxHighlighter.Lang.Python, Flavour.Editor)
        assertTrue(def.any { it.start == 5 && it.role == SyntaxRole.Type })
        val not = SyntaxHighlighter.highlight("undef foo", SyntaxHighlighter.Lang.Python, Flavour.Editor)
        assertTrue(not.none { it.start == 6 && it.role == SyntaxRole.Type })
    }

    private fun timed(lang: SyntaxHighlighter.Lang, src: String) {
        val start = System.nanoTime()
        SyntaxHighlighter.highlight(src, lang, Flavour.Editor)
        val ms = (System.nanoTime() - start) / 1_000_000
        assertTrue("$lang took $ms ms", ms < 1_000)
    }

    @Test fun anAdversarialSixtyFourKiBLineIsFastInEveryLanguage() {
        val n = 64 * 1024
        val lines = mapOf(
            SyntaxHighlighter.Lang.Css to "a".repeat(n),
            SyntaxHighlighter.Lang.Markdown to "](".repeat(n / 2),
            SyntaxHighlighter.Lang.Bash to "\${".repeat(n / 2),
            SyntaxHighlighter.Lang.Html to "<!a".repeat(n / 3),
            SyntaxHighlighter.Lang.TypeScript to "/*".repeat(n / 2),
            SyntaxHighlighter.Lang.Json to "\"".repeat(n),
            SyntaxHighlighter.Lang.Yaml to "a:".repeat(n / 2),
            SyntaxHighlighter.Lang.Python to "'''".repeat(n / 3),
        )
        for ((lang, src) in lines) timed(lang, src)
        assertTrue(SyntaxHighlighter.highlight("x".repeat(SyntaxHighlighter.MAX_LINE + 1), SyntaxHighlighter.Lang.Css, Flavour.Editor).isEmpty())
    }

    @Test fun malformedUtf8IsReplacedAndHighlightedWithoutACrash() {
        val bytes = "const a = 1;\n".toByteArray() + byteArrayOf(0xC3.toByte(), 0x28, 0xFF.toByte(), 0xFE.toByte()) + "\nlet b = 2;".toByteArray()
        val text = String(bytes, Charsets.UTF_8)
        assertTrue(text.contains('�'))
        val spans = SyntaxHighlighter.highlight(text, SyntaxHighlighter.Lang.TypeScript, Flavour.Editor)
        assertTrue(spans.any { text.substring(it.start, it.end) == "const" })
    }
}
