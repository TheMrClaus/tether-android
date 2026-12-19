package com.tether.app.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Security (sign-in limits): the app must NEVER send forwarding headers itself on any HTTP or WebSocket request: that would let
 * the app pick its own sign-in key (the server reads these only from a trusted proxy hop). No main source of any module or the app
 * may carry one of these header names as a string literal, except [ClientIpCopy] (the Settings words that NAME the headers a
 * proxy adds; it sends nothing).
 */
class ForwardingHeaderGuardTest {
    private val names = Regex(
        "[\"']\\s*(x-forwarded-[a-z]+|x-real-ip|cf-connecting-ip|true-client-ip|forwarded)\\s*[\"']",
        RegexOption.IGNORE_CASE,
    )

    private fun repoRoot(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "settings.gradle.kts").exists()) dir = dir.parentFile
        return requireNotNull(dir) { "repo root not found" }
    }

    /** `src/main` of every core module, feature module and the app. */
    private fun mainRoots(root: File): List<File> =
        listOf("core", "feature").flatMap { group -> File(root, group).listFiles().orEmpty().map { File(it, "src/main") } } + File(root, "app/src/main")

    internal fun offenders(root: File): List<String> =
        mainRoots(root).filter { it.isDirectory }.flatMap { dir ->
            dir.walkTopDown().filter { it.isFile && it.extension == "kt" && it.name != "ClientIpCopy.kt" }.flatMap { f ->
                f.readLines().withIndex().filter { names.containsMatchIn(it.value) }.map { "${f.relativeTo(root)}:${it.index + 1}" }
            }.toList()
        }

    @Test fun noMainSourceSendsAForwardingHeader() {
        val root = repoRoot()
        assertEquals("forwarding header names in main sources", emptyList<String>(), offenders(root))
        // The scan reaches real sources (a guard that scans nothing proves nothing).
        assertTrue(File(root, "core/net/src/main/java/com/tether/app/client/ConsoleOrigin.kt").isFile)
    }

    @Test fun theScanSeesAHeaderLiteral() {
        assertTrue(names.containsMatchIn(""".header("X-Forwarded-For", "1.2.3.4")"""))
        assertTrue(names.containsMatchIn("""addHeader("cf-connecting-ip", ip)"""))
        assertTrue(names.containsMatchIn("""setRequestProperty("Forwarded", x)"""))
    }
}
