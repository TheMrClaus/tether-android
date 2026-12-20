package com.tether.app.ui.chat

import java.io.File
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

/**
 * Android compiles regexes with ICU, the JVM unit tests with java.util.regex. The JVM accepts flags ICU rejects, so a pattern that
 * passes every unit test can still throw PatternSyntaxException on a phone (1.6.40: `Regex("(?U)\\s+")` in TaskRowModel crashed the
 * app the moment a chat rendered). This scans every main source for the JVM-only inline flags (?U) / (?d) and (?c).
 */
class IcuRegexSafetyTest {
    @Test
    fun noMainSourceUsesAJvmOnlyInlineRegexFlag() {
        var root = File(".").absoluteFile
        while (!File(root, "settings.gradle.kts").exists()) root = root.parentFile ?: error("repo root not found")
        val jvmOnly = Regex("""\(\?[a-zA-Z-]*[Udc][a-zA-Z-]*[):]""")
        val offenders = root.walkTopDown()
            .onEnter { it.name != "build" && it.name != ".git" && it.name != "node_modules" }
            .filter { it.isFile && it.extension == "kt" && "/src/main/" in it.invariantSeparatorsPath }
            .flatMap { f -> f.readLines().withIndex().filter { jvmOnly.containsMatchIn(it.value) }.map { "${f.relativeTo(root)}:${it.index + 1}" } }
            .toList()
        assertTrue("JVM-only regex flag (ICU rejects it on Android): $offenders", offenders.isEmpty())
    }

    @Test
    fun oneLineCollapsesUnicodeWhitespaceLikeJsS() {
        assertEquals("a b c", oneLine("a  　 b\t\tc"))
    }
}
