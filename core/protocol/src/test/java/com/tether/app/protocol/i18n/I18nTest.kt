package com.tether.app.protocol.i18n

import java.lang.management.ManagementFactory
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class I18nTest {
    private val table: PtTable.() -> Unit = {
        text("Open", "Abrir")
        text("Open", "Aberto", ctx = "state")
        text("Hello {name}", "Olá {name}")
        plural("{n} file", "{n} files", "{n} arquivo", "{n} arquivos")
        plural("{n} step", "{n} steps", "{n} passo", "{n} passos", ptZero = "nenhum passo")
    }

    private fun files(n: Int) = trn(n, "{n} file", "{n} files")

    private fun steps(n: Int) = trn(n, "{n} step", "{n} steps")

    @Test
    fun englishReturnsTheLiteralItself() {
        val literal = "Plain words"
        assertSame(literal, tr(literal))
        assertSame(literal, tr(literal, ctx = "any"))
        assertEquals("en", I18n.current)
    }

    @Test
    fun placeholdersAreReplacedInOnePass() {
        assertEquals("a \$1 \\ b", tr("a {x} b", "x" to "\$1 \\"))
        assertEquals("{y} and z", tr("{x} and {y}", "x" to "{y}", "y" to "z"))
        assertEquals("{x} and {x}", tr("{a} and {a}", "a" to "{x}"))
        assertEquals("\$5 for Ana", tr("\$5 for {who}", "who" to "Ana"))
        assertEquals("{Ana}", tr("{{who}}", "who" to "Ana"))
    }

    @Test
    fun aMissingArgumentStaysAsWritten() {
        assertEquals("Ana and {other}", tr("{who} and {other}", "who" to "Ana"))
        assertEquals("{who}", tr("{who}"))
        assertEquals("tether/{name", tr("tether/{name", "name" to "x"))
        assertEquals("<name> {}", tr("<name> {}", "name" to "x"))
        assertEquals("null", tr("{v}", "v" to null))
    }

    @Test
    fun englishPlurals() {
        assertEquals(listOf("0 files", "1 file", "2 files", "1500 files"), listOf(0, 1, 2, 1500).map(::files))
        assertEquals("2 files in src", trn(2, "{n} file in {dir}", "{n} files in {dir}", "dir" to "src"))
        assertEquals("1,500 files", trn(1500, "{n} file", "{n} files", "n" to "1,500"))
    }

    @Test
    fun portuguesePlurals() {
        I18n.use("pt-BR", table) {
            assertEquals(listOf("0 arquivo", "1 arquivo", "2 arquivos", "1500 arquivos"), listOf(0, 1, 2, 1500).map(::files))
            assertEquals(listOf("nenhum passo", "1 passo", "2 passos", "1500 passos"), listOf(0, 1, 2, 1500).map(::steps))
        }
    }

    @Test
    fun contextSeparatesEqualEnglish() {
        I18n.use("pt-BR", table) {
            assertEquals("Abrir", tr("Open"))
            assertEquals("Aberto", tr("Open", ctx = "state"))
            assertEquals("Open", tr("Open", ctx = "other"))
            assertEquals("Olá Ana", tr("Hello {name}", "name" to "Ana"))
        }
    }

    @Test
    fun aMissingEntryFallsBackToEnglish() {
        I18n.use("pt-BR", table) {
            assertEquals("No entry here", tr("No entry here"))
            assertEquals("No entry for Ana", tr("No entry for {who}", "who" to "Ana"))
            assertEquals("0 rows", trn(0, "{n} row", "{n} rows"))
            assertEquals("1 row", trn(1, "{n} row", "{n} rows"))
        }
    }

    @Test
    fun useRestoresTheLanguageAlsoAfterAFailure() {
        runCatching { I18n.use("pt-BR") { error("boom") } }
        assertEquals("en", I18n.current)
        I18n.use("pt-BR") {
            I18n.use("en") { assertEquals("en", I18n.current) }
            assertEquals("pt-BR", I18n.current)
        }
    }

    @Test
    fun followTakesTheFirstEnglishOrPortugueseTag() {
        val both = listOf("en", "pt-BR")
        assertEquals("pt-BR", I18n.pick("pt-PT,en-US", both))
        assertEquals("pt-BR", I18n.pick("fr-FR,pt-BR", both))
        assertEquals("en", I18n.pick("en-GB,pt-BR", both))
        assertEquals("en", I18n.pick("de-DE", both))
        assertEquals("en", I18n.pick("", both))
        assertEquals("en", I18n.pick("pt-BR", listOf("en")))
    }

    @Test
    fun thePhonesLanguageIsFollowed() = I18n.use("en") {
        assertEquals(listOf("en", "pt-BR"), I18n.LISTED)
        assertEquals(true, I18n.follow("pt-BR"))
        assertEquals("pt-BR", I18n.current)
        assertEquals(false, I18n.follow("pt-PT,en-US"))
        assertEquals("pt-BR", I18n.current)
        assertEquals(true, I18n.follow("de-DE"))
        assertEquals("en", I18n.current)
    }

    @Test
    fun displayLocale() {
        assertSame(Locale.US, I18n.locale(Locale.US))
        I18n.use("pt-BR") { assertEquals("pt-BR", I18n.locale(Locale.US).toLanguageTag()) }
    }

    private val rows by perLanguage { listOf(tr("Open")) }

    @Test
    fun perLanguageKeepsOneInstancePerLanguage() {
        val english = rows
        assertSame(english, rows)
        I18n.use("pt-BR", table) {
            val portuguese = rows
            assertNotSame(english, portuguese)
            assertEquals(listOf("Abrir"), portuguese)
            assertSame(portuguese, rows)
        }
        assertSame(english, rows)
    }

    @Test
    fun manyThreadsReadTheSameText() {
        I18n.use("pt-BR", table) {
            val pool = Executors.newFixedThreadPool(8)
            try {
                val jobs = List(64) {
                    Callable { List(200) { i -> tr("Hello {name}", "name" to i) + files(i) + rows.first() } }
                }
                val expected = List(200) { i -> "Olá $i" + (if (i <= 1) "$i arquivo" else "$i arquivos") + "Abrir" }
                for (result in pool.invokeAll(jobs)) assertEquals(expected, result.get())
            } finally {
                pool.shutdown()
            }
        }
    }

    @Test
    fun englishWithoutArgumentsDoesNotAllocate() {
        val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        val id = Thread.currentThread().id
        var length = 0
        fun run() = repeat(100_000) { length += tr("Plain words").length + tr("Open", ctx = "state").length + rows.size }
        repeat(3) { run() }
        val before = threads.getThreadAllocatedBytes(id)
        run()
        val used = threads.getThreadAllocatedBytes(id) - before
        // One object per call would be over 1.6 MB; the margin covers the measurement itself.
        assertTrue("allocated $used bytes", used < 100_000)
        assertTrue(length > 0)
    }
}
